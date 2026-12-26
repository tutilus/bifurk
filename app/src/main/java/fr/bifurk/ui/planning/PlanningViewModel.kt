package fr.bifurk.ui.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.bifurk.analysis.RouteAnalyzer
import fr.bifurk.analysis.RouteSimilarity
import fr.bifurk.analysis.TrackPath
import fr.bifurk.data.export.GpxFiles
import fr.bifurk.data.geocoding.Geocoder
import fr.bifurk.data.location.LocationException
import fr.bifurk.data.location.LocationSource
import fr.bifurk.data.routing.ProfileCatalog
import fr.bifurk.data.routing.RoutingEngine
import fr.bifurk.data.routing.RoutingException
import fr.bifurk.data.settings.BikeStore
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.data.settings.RoutingServerStore
import fr.bifurk.data.trips.CurrentTrip
import fr.bifurk.data.trips.CurrentTripStore
import fr.bifurk.data.trips.TripStore
import fr.bifurk.gpx.GpxOptions
import fr.bifurk.gpx.GpxWriter
import fr.bifurk.gpx.gpxFileName
import fr.bifurk.model.BikeType
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RouteStats
import fr.bifurk.model.RouteVariant
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.Trip
import fr.bifurk.model.TripSummary
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.Poi
import fr.bifurk.ui.format.formatPosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

sealed interface SearchState {
    /** Moins de [PlanningViewModel.MIN_QUERY_LENGTH] caractères : rien n'est envoyé. */
    data object TooShort : SearchState
    data object Loading : SearchState
    data class Results(val places: List<Place>) : SearchState
    data object NoResult : SearchState
    data class Failed(val message: String) : SearchState
}

sealed interface RouteState {
    /** Départ ou arrivée manquant. */
    data object Idle : RouteState
    data object NeedsConsent : RouteState
    data object NeedsServer : RouteState

    /** Calcul lancé : chaque variante avance de son côté, dans l'ordre du catalogue. */
    data class Variants(val items: List<VariantRoute>) : RouteState {
        /** Échec commun à toutes les variantes (clé refusée, serveur injoignable…). */
        val commonFailure: VariantState.Failed?
            get() = items.map { it.state as? VariantState.Failed ?: return null }.distinct().singleOrNull()
    }
}

/** @property sameAs variante précédente qui suit presque le même trajet, s'il y en a une. */
data class VariantRoute(val variant: RouteVariant, val state: VariantState, val sameAs: RouteVariant? = null)

/** Renseigne [VariantRoute.sameAs] d'après les tracés déjà calculés. */
private fun List<VariantRoute>.markSimilar(): List<VariantRoute> = mapIndexed { i, item ->
    val track = (item.state as? VariantState.Ready)?.track
    val twin = track?.let {
        take(i).find { o -> (o.state as? VariantState.Ready)?.let { r -> RouteSimilarity.nearlySame(r.track.points, track.points) } == true }
    }
    item.copy(sameAs = twin?.variant)
}

sealed interface VariantState {
    data object Loading : VariantState
    data class Ready(val track: RoutedTrack, val stats: RouteStats) : VariantState
    data class Failed(val message: String, val settingsHint: Boolean) : VariantState
}

data class PlanningUiState(
    val stops: Stops = Stops(),
    val bikes: List<BikeType> = emptyList(),
    val bike: BikeType? = null,
    /** Point en cours de recherche ; `null` quand le panneau est replié. */
    val editing: Long? = null,
    /** Point en cours de placement au centre de la carte. */
    val picking: Long? = null,
    val location: LocationState = LocationState.Idle,
    val query: String = "",
    val search: SearchState = SearchState.TooShort,
    val geocodingAllowed: Boolean = false,
    val route: RouteState = RouteState.Idle,
    /** Variante mise en avant ; conservée d'un calcul à l'autre. */
    val selectedVariant: RouteVariant? = null,
    val coloring: RouteColoring = RouteColoring.SAFETY,
    /** Point repéré sur le profil et sur la carte : distance (m) depuis le départ de la variante sélectionnée. */
    val cursorM: Double? = null,
    /** Trajets enregistrés, le plus récent d'abord. */
    val trips: List<Trip> = emptyList(),
    /** Trajet enregistré dont vient celui affiché, modifié ou non depuis. */
    val tripId: Long? = null,
    val export: ExportState = ExportState.Idle,
) {
    val openedTrip: Trip? get() = trips.find { it.id == tripId }

    /** Le trajet affiché est complet et diffère de sa version enregistrée, ou n'en a pas. */
    val unsaved: Boolean
        get() = stops.waypoints() != null &&
            openedTrip.let { it == null || it.places != stops.places() || it.bikeId != bike?.id }

    /** « Travail – Sécurisée » : nom du trajet enregistré, ou ses extrémités, et variante sélectionnée. */
    val exportName: String?
        get() {
            val places = stops.places()
            val variant = selectedVariant ?: return null
            if (places.size < 2) return null
            val trip = openedTrip?.takeIf { !unsaved }?.name ?: "${places.first().title} – ${places.last().title}"
            return "$trip – ${variant.label}"
        }

    /** Chiffres à enregistrer avec le trajet. */
    val summary: TripSummary?
        get() = selectedVariant?.let { variant ->
            selectedRoute?.stats?.let { TripSummary(variant.id, it.distanceM, it.durationS, it.elevation?.ascentM) }
        }

    /** Résultat de la variante sélectionnée, s'il est déjà calculé. */
    val selectedRoute: VariantState.Ready?
        get() = (route as? RouteState.Variants)?.items?.find { it.variant == selectedVariant }
            ?.state as? VariantState.Ready

    /** Variantes déjà calculées, sélectionnée comprise. */
    val readyRoutes: List<Pair<RouteVariant, VariantState.Ready>>
        get() = (route as? RouteState.Variants)?.items.orEmpty()
            .mapNotNull { item -> (item.state as? VariantState.Ready)?.let { item.variant to it } }
}

private fun Stops.places(): List<Place> = items.mapNotNull { it.place }

/** Export GPX de la variante sélectionnée. */
sealed interface ExportState {
    data object Idle : ExportState
    data object Working : ExportState
    data object Saved : ExportState

    /** @property uri fichier temporaire à transmettre à l'application choisie. */
    data class ReadyToShare(val uri: String) : ExportState
    data class Failed(val message: String) : ExportState
}

/** Demande de position actuelle, depuis le panneau de recherche. */
sealed interface LocationState {
    data object Idle : LocationState
    data object Locating : LocationState
    data class Failed(val message: String) : LocationState
}

/** Tout ce dont dépend le calcul ; un changement le relance. */
private data class RouteInputs(
    val waypoints: List<LatLon>?,
    val allowed: Boolean,
    val configured: Boolean,
    val bike: BikeType,
)

@HiltViewModel
class PlanningViewModel @Inject constructor(
    private val geocoder: Geocoder,
    private val settings: ConsentStore,
    private val servers: RoutingServerStore,
    private val engine: RoutingEngine,
    private val catalog: ProfileCatalog,
    private val analyzer: RouteAnalyzer,
    private val locations: LocationSource,
    private val bikeStore: BikeStore,
    private val tripStore: TripStore,
    private val currentTrip: CurrentTripStore,
    private val gpxFiles: GpxFiles,
) : ViewModel() {

    private val _state = MutableStateFlow(PlanningUiState(selectedVariant = catalog.variants.first(), bikes = catalog.bikes))
    val state: StateFlow<PlanningUiState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var locationJob: Job? = null
    private var exportJob: Job? = null
    private var mapCenter: LatLon? = null
    private val retries = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            settings.consents.collect { c -> _state.update { it.copy(geocodingAllowed = c.geocoding) } }
        }
        // Vélo mémorisé, ou vélo par défaut s'il n'y en a pas (ou s'il a disparu du catalogue).
        viewModelScope.launch {
            bikeStore.bikeId.collect { id ->
                _state.update { it.copy(bike = catalog.bikes.find { b -> b.id == id } ?: catalog.defaultBike) }
            }
        }
        viewModelScope.launch {
            tripStore.trips.collect { trips -> _state.update { it.copy(trips = trips) } }
        }
        // Reprend le trajet affiché la dernière fois, puis mémorise chaque changement.
        viewModelScope.launch {
            currentTrip.load()?.let { saved ->
                _state.update { s ->
                    // L'utilisateur a pu commencer un autre trajet entre-temps.
                    if (s.stops != Stops() || s.editing != null) s else s.withTrip(saved.places, saved.tripId, saved.variantId)
                }
            }
            _state.map { s -> CurrentTrip(s.stops.items.map { it.place }, s.tripId, s.selectedVariant?.id) }
                .distinctUntilChanged()
                .collect(currentTrip::save)
        }
        // Un trajet enregistré avant la fin du calcul reçoit ses chiffres dès qu'ils sont connus.
        viewModelScope.launch {
            _state.map { s -> s.openedTrip?.takeIf { it.summary == null && !s.unsaved }?.let { t -> s.summary?.let { t.id to it } } }
                .filterNotNull()
                .distinctUntilChanged()
                .collect { (id, summary) -> tripStore.setSummary(id, summary) }
        }
        // Recalcul dès que les points du trajet, le vélo, le consentement ou le serveur changent ; un nouveau
        // calcul annule le précédent.
        viewModelScope.launch {
            combine(
                _state.map { it.stops.waypoints() }.distinctUntilChanged(),
                settings.consents.map { it.routing }.distinctUntilChanged(),
                servers.routingServer.distinctUntilChanged(),
                _state.map { it.bike }.filterNotNull().distinctUntilChanged(),
                retries,
            ) { waypoints, allowed, server, bike, _ -> RouteInputs(waypoints, allowed, server.isConfigured, bike) }
                .collectLatest { (waypoints, allowed, configured, bike) ->
                    when {
                        waypoints == null -> showRoute(RouteState.Idle)
                        !allowed -> showRoute(RouteState.NeedsConsent)
                        !configured -> showRoute(RouteState.NeedsServer)
                        else -> computeVariants(waypoints, bike)
                    }
                }
        }
    }

    private fun PlanningUiState.withTrip(places: List<Place?>, tripId: Long?, variantId: String?) = copy(
        stops = Stops.of(places),
        tripId = tripId,
        selectedVariant = catalog.variants.find { it.id == variantId } ?: selectedVariant,
        editing = null,
        picking = null,
        cursorM = null,
    )

    /** Affiche un trajet enregistré, avec son vélo et sa variante, à la place du trajet en cours. */
    fun openTrip(trip: Trip) {
        stopSearching()
        val bike = catalog.bikes.find { it.id == trip.bikeId }
        // Points et vélo ensemble : un seul calcul, et le trajet n'apparaît pas comme modifié.
        _state.update { it.withTrip(trip.places, trip.id, trip.summary?.variantId).copy(bike = bike ?: it.bike) }
        bike?.let(::selectBike)
    }

    fun newTrip() {
        stopSearching()
        _state.update { it.withTrip(emptyList(), tripId = null, variantId = null) }
    }

    /** Enregistre le trajet affiché comme nouveau trajet. */
    fun saveTrip(name: String) {
        val s = _state.value
        val bike = s.bike ?: return
        if (s.stops.waypoints() == null || name.isBlank()) return
        viewModelScope.launch {
            val id = tripStore.create(name.trim(), s.stops.places(), bike.id, s.summary)
            _state.update { it.copy(tripId = id) }
        }
    }

    /** Remplace la version enregistrée par le trajet affiché. */
    fun updateTrip() {
        val s = _state.value
        val bike = s.bike ?: return
        val trip = s.openedTrip ?: return
        if (s.stops.waypoints() == null) return
        viewModelScope.launch { tripStore.replace(trip.id, s.stops.places(), bike.id, s.summary) }
    }

    fun renameTrip(id: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { tripStore.rename(id, name.trim()) }
    }

    /** Le trajet affiché reste à l'écran, mais redevient non enregistré si c'est lui. */
    fun deleteTrip(id: Long) {
        viewModelScope.launch {
            tripStore.delete(id)
            _state.update { if (it.tripId == id) it.copy(tripId = null) else it }
        }
    }

    /** Écrit la variante sélectionnée dans le document [uri], créé par l'utilisateur. */
    fun saveGpx(uri: String, options: GpxOptions, pois: List<Poi> = emptyList()) = export(options, pois) { _, content ->
        gpxFiles.save(uri, content)
        ExportState.Saved
    }

    /** Prépare le fichier à partager ; l'écran ouvre ensuite le sélecteur d'Android. */
    fun shareGpx(options: GpxOptions, pois: List<Poi> = emptyList()) = export(options, pois) { name, content ->
        ExportState.ReadyToShare(gpxFiles.share(gpxFileName(name), content))
    }

    fun shareFailed() = _state.update { it.copy(export = ExportState.Failed("Aucune application ne peut recevoir ce fichier.")) }

    fun closeExport() {
        exportJob?.cancel()
        _state.update { it.copy(export = ExportState.Idle) }
    }

    private fun export(options: GpxOptions, pois: List<Poi>, write: suspend (name: String, content: String) -> ExportState) {
        val s = _state.value
        val name = s.exportName
        val points = s.selectedRoute?.track?.points.orEmpty()
        if (name == null || points.isEmpty()) {
            _state.update { it.copy(export = ExportState.Failed("Le tracé n'est plus disponible. Attendez la fin du calcul, puis réessayez.")) }
            return
        }
        exportJob?.cancel()
        _state.update { it.copy(export = ExportState.Working) }
        exportJob = viewModelScope.launch {
            val result = try {
                val content = withContext(Dispatchers.Default) { GpxWriter.write(name, points, s.stops.places(), options, pois = pois) }
                write(name, content)
            } catch (e: IOException) {
                ExportState.Failed("Impossible d'écrire le fichier. Vérifiez l'espace libre ou choisissez un autre dossier.")
            }
            _state.update { it.copy(export = result) }
        }
    }

    private fun showRoute(route: RouteState) = _state.update { it.copy(route = route, cursorM = null) }

    /** Calcule toutes les variantes en parallèle ; chacune s'affiche dès qu'elle est prête. */
    private suspend fun computeVariants(waypoints: List<LatLon>, bike: BikeType) = coroutineScope {
        showRoute(RouteState.Variants(catalog.variants.map { VariantRoute(it, VariantState.Loading) }))
        catalog.variants.forEach { variant ->
            launch {
                val result = compute(waypoints, bike, variant)
                _state.update { s ->
                    val current = s.route as? RouteState.Variants ?: return@update s
                    s.copy(route = RouteState.Variants(current.items.map { if (it.variant == variant) it.copy(state = result) else it }.markSimilar()))
                }
            }
        }
    }

    private suspend fun compute(waypoints: List<LatLon>, bike: BikeType, variant: RouteVariant): VariantState = try {
        val profile = catalog.resolve(variant, bike)
        val track = engine.route(RouteRequest(waypoints, profile.name, profile.overrides))
        VariantState.Ready(track, analyzer.analyze(track, catalog.speeds(bike)))
    } catch (e: CancellationException) {
        throw e
    } catch (e: RoutingException) {
        VariantState.Failed(
            e.message.orEmpty(),
            settingsHint = e is RoutingException.Unauthorized || e is RoutingException.NotConfigured,
        )
    }

    /** Le repère disparaît avec la variante : la même distance désignerait un autre endroit. */
    fun selectVariant(variant: RouteVariant) = _state.update {
        if (it.selectedVariant == variant) it else it.copy(selectedVariant = variant, cursorM = null)
    }

    /** Appui sur un tracé de la carte. */
    fun selectVariant(id: String) {
        catalog.variants.find { it.id == id }?.let(::selectVariant)
    }

    /** Repère placé depuis le profil, à [distanceM] du départ. */
    fun setCursor(distanceM: Double) = _state.update { if (it.selectedRoute == null) it else it.copy(cursorM = distanceM) }

    /** Repère placé depuis la carte, au point du tracé sélectionné le plus proche. */
    fun setCursor(position: LatLon) {
        val track = _state.value.selectedRoute?.track ?: return
        TrackPath(track.points).nearest(position)?.let(::setCursor)
    }

    fun clearCursor() = _state.update { it.copy(cursorM = null) }

    fun setColoring(coloring: RouteColoring) = _state.update { it.copy(coloring = coloring) }

    fun selectBike(bike: BikeType) {
        viewModelScope.launch { bikeStore.saveBike(bike.id) }
    }

    fun retryRoute() = retries.update { it + 1 }

    fun enableRouting() {
        viewModelScope.launch { settings.saveConsents(settings.consents.first().copy(routing = true)) }
    }

    fun edit(id: Long) {
        stopSearching()
        _state.update { it.copy(editing = id) }
    }

    /** Referme la recherche ; une étape ajoutée mais jamais remplie disparaît. */
    fun cancelEdit() {
        stopSearching()
        _state.update { it.copy(editing = null, stops = it.stops.withoutEmpty(it.editing)) }
    }

    private fun stopSearching() {
        searchJob?.cancel()
        locationJob?.cancel()
        _state.update { it.copy(query = "", search = SearchState.TooShort, location = LocationState.Idle) }
    }

    private fun Stops.withoutEmpty(id: Long?): Stops =
        if (id != null && role(id) == StopRole.STEP && this[id]?.place == null) remove(id) else this

    /** Autocomplétion : la recherche part [DEBOUNCE_MS] après la dernière frappe. */
    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        launchSearch(query, DEBOUNCE_MS)
    }

    /** Touche « Rechercher » du clavier : pas d'attente. */
    fun searchNow() = launchSearch(_state.value.query, 0)

    fun select(place: Place) {
        val id = _state.value.editing ?: return
        stopSearching()
        _state.update { it.copy(stops = it.stops.set(id, place), editing = null) }
    }

    /** Ajoute une étape avant l'arrivée et ouvre sa recherche. */
    fun addStep() {
        if (!_state.value.stops.canAdd) return
        _state.update { it.copy(stops = it.stops.addStep()) }
        edit(_state.value.stops.items.let { it[it.lastIndex - 1].id })
    }

    fun removeStop(id: Long) = _state.update { it.copy(stops = it.stops.remove(id)) }

    fun moveStop(from: Int, to: Int) = _state.update { it.copy(stops = it.stops.move(from, to)) }

    fun reverse() = _state.update { it.copy(stops = it.stops.reversed()) }

    /** Appui long sur la carte. */
    fun addFromMap(position: LatLon) = _state.update { it.copy(stops = it.stops.addFromMap(mapPlace(position))) }

    /**
     * Point du trajet qui suit [position] le long du tracé sélectionné ; `null` sans tracé.
     */
    fun stopAfter(position: LatLon): Long? {
        val s = _state.value
        val path = s.selectedRoute?.let { TrackPath(it.track.points) } ?: return null
        val pulled = path.nearest(position) ?: return null
        val known = s.stops.items.filter { it.place != null }
        val distances = path.distancesOf(known.mapNotNull { it.place?.position })
        val next = (1 until known.lastIndex).firstOrNull { distances[it] > pulled } ?: known.lastIndex
        return known[next].id
    }

    /**
     * Tracé sélectionné tiré de [from] à [to] : nouvelle étape, entre les deux points du trajet qui encadrent
     * [from] le long du tracé. Relâchée sur place, elle se pose sur le tracé.
     */
    fun pullRoute(from: LatLon, to: LatLon) {
        val next = stopAfter(from) ?: return
        _state.update { s ->
            val path = s.selectedRoute?.takeIf { to == from }?.let { TrackPath(it.track.points) }
            val position = path?.nearest(from)?.let(path::positionAt) ?: to
            s.copy(stops = s.stops.insertBefore(next, mapPlace(position)))
        }
    }

    /** Ajoute [place], proche du tracé sélectionné, là où le trajet passe devant. */
    fun addNearRoute(place: Place) {
        val next = stopAfter(place.position) ?: return
        _state.update { it.copy(stops = it.stops.insertBefore(next, place)) }
    }

    /** Marqueur déposé ailleurs sur la carte. */
    fun moveMarker(id: Long, position: LatLon) = _state.update { it.copy(stops = it.stops.set(id, mapPlace(position))) }

    /** Passe de la recherche au placement du point au centre de la carte. */
    fun startPicking() {
        val id = _state.value.editing ?: return
        stopSearching()
        _state.update { it.copy(editing = null, picking = id) }
    }

    fun confirmPicking() {
        val center = mapCenter ?: return
        _state.update { s -> s.picking?.let { s.copy(stops = s.stops.set(it, mapPlace(center)), picking = null) } ?: s }
    }

    fun cancelPicking() = _state.update { it.copy(picking = null, stops = it.stops.withoutEmpty(it.picking)) }

    /** À appeler une fois l'autorisation Android demandée ; un refus donne un message. */
    fun useMyLocation() {
        locationJob?.cancel()
        locationJob = viewModelScope.launch {
            _state.update { it.copy(location = LocationState.Locating) }
            try {
                select(Place("Ma position", "", locations.current()))
            } catch (e: LocationException) {
                _state.update { it.copy(location = LocationState.Failed(e.message.orEmpty())) }
            }
        }
    }

    // Pas de recherche d'adresse inverse : elle enverrait la position exacte du point.
    // Les coordonnées distinguent plusieurs points dans la liste.
    private fun mapPlace(position: LatLon) = Place("Point ${formatPosition(position)}", "", position)

    fun onMapMoved(center: LatLon) {
        mapCenter = center
    }

    fun enableGeocoding() {
        viewModelScope.launch {
            settings.saveConsents(settings.consents.first().copy(geocoding = true))
            // Sans attendre que le flux des consentements le répercute : la relance en dépend.
            _state.update { it.copy(geocodingAllowed = true) }
            searchNow()
        }
    }

    private fun launchSearch(query: String, wait: Long) {
        searchJob?.cancel()
        val q = query.trim()
        if (q.length < MIN_QUERY_LENGTH || !_state.value.geocodingAllowed) {
            _state.update { it.copy(search = SearchState.TooShort) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(wait)
            _state.update { it.copy(search = SearchState.Loading) }
            val result = try {
                val places = geocoder.search(q, near = mapCenter)
                if (places.isEmpty()) SearchState.NoResult else SearchState.Results(places)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                SearchState.Failed("Recherche impossible. Vérifiez la connexion, puis réessayez.")
            }
            _state.update { if (it.query.trim() == q) it.copy(search = result) else it }
        }
    }

    companion object {
        const val MIN_QUERY_LENGTH = 3
        const val DEBOUNCE_MS = 300L
    }
}
