package fr.bifurk.ui.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.bifurk.analysis.JourneyPoint
import fr.bifurk.analysis.RouteAnalyzer
import fr.bifurk.analysis.StagePlan
import fr.bifurk.analysis.StagePlanner
import fr.bifurk.analysis.TrackPath
import fr.bifurk.analysis.slice
import fr.bifurk.data.geocoding.Geocoder
import fr.bifurk.data.location.LocationSource
import fr.bifurk.data.routing.Loop
import fr.bifurk.data.routing.LoopFinder
import fr.bifurk.data.routing.ProfileCatalog
import fr.bifurk.data.routing.RoutingEngine
import fr.bifurk.data.routing.RoutingException
import fr.bifurk.data.settings.BikeStore
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.data.trips.JourneyStore
import fr.bifurk.data.trips.StopNamer
import fr.bifurk.data.trips.isUnnamed
import fr.bifurk.data.trips.named
import fr.bifurk.data.trips.stageName
import fr.bifurk.model.BikeType
import fr.bifurk.model.Journey
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RouteVariant
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.StopKind
import fr.bifurk.model.Trip
import fr.bifurk.model.TripSummary
import fr.bifurk.ui.map.MapMarker
import fr.bifurk.ui.map.MarkerKind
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.abs

/** Création d'un voyage : ses points, son chemin, puis ses étapes. Pour une balade sans passage choisi, [LOOPS] en propose. */
enum class DraftStep { POINTS, LOOPS, PATH, STAGES }

/** Tracé d'une variante. */
class DraftRoute(val track: RoutedTrack, val path: TrackPath, val summary: TripSummary)

/** Boucle proposée, et ses chiffres. */
class DraftLoop(val loop: Loop, val path: TrackPath, val summary: TripSummary)

/** Recherche de boucles. */
sealed interface LoopsState {
    data object Searching : LoopsState

    /** @property loops vide si aucune ne convient. */
    data class Found(val loops: List<DraftLoop>, val selected: Int = 0) : LoopsState
    data class Failed(val message: String) : LoopsState
}

data class DraftStage(val plan: StagePlan, val summary: TripSummary)

/** Découpage calculé, avec le tracé et les points dont il vient. */
data class DraftPlan(val route: DraftRoute, val stops: Stops, val nights: Set<Long>, val stages: List<DraftStage>)

/**
 * @property journey voyage redécoupé, ou `null` pour un nouveau ;
 * @property loop balade : l'arrivée est le départ ; [loopKm] : distance voulue, sans lieu de passage ;
 * @property nights points où l'utilisateur veut s'arrêter, et [pinned] ceux d'entre eux que le découpage avait proposés ;
 * @property routes variantes calculées ; pendant un calcul, les précédentes restent affichées ;
 * @property namesAllowed accord pour chercher la commune des arrêts ;
 * @property computing variantes en cours de calcul, et [failures] raisons de celles qui manquent.
 */
data class JourneyDraftState(
    val step: DraftStep = DraftStep.POINTS,
    val journey: Journey? = null,
    val stops: Stops = Stops(max = Stops.MAX_JOURNEY),
    val loop: Boolean = false,
    val loopKm: Int = DEFAULT_LOOP_KM,
    val loops: LoopsState = LoopsState.Searching,
    val nights: Set<Long> = emptySet(),
    val pinned: Set<Long> = emptySet(),
    val editing: Long? = null,
    val picking: Long? = null,
    val variants: List<RouteVariant> = emptyList(),
    val selected: RouteVariant? = null,
    val bikes: List<BikeType> = emptyList(),
    val bike: BikeType? = null,
    val routingAllowed: Boolean = true,
    val routes: Map<RouteVariant, DraftRoute> = emptyMap(),
    val computing: Set<RouteVariant> = emptySet(),
    val failures: Map<RouteVariant, String> = emptyMap(),
    val kmPerDay: Int = DEFAULT_KM,
    val plan: DraftPlan? = null,
    /** Communes trouvées, par position d'arrêt. */
    val names: Map<LatLon, String> = emptyMap(),
    val namesAllowed: Boolean = false,
    val saving: Boolean = false,
    val revision: Int = 0,
    /** Change à chaque voyage commencé ou repris, même avec les mêmes points : son calcul repart. */
    val session: Int = 0,
) {
    val complete: Boolean get() = stops.waypoints() != null
    val route: DraftRoute? get() = routes[selected]

    /** Étapes du tracé affiché ; vide tant qu'elles ne lui correspondent pas. */
    val stages: List<DraftStage>
        get() = plan?.takeIf { it.route === route }?.stages.orEmpty().map { stage ->
            stage.copy(plan = stage.plan.copy(places = stage.plan.places.map { p -> names[p.position]?.takeIf { p.isUnnamed }?.let(p::named) ?: p }))
        }

    /** Arrêts à nommer, déjà nommés ou non dans [names]. */
    val unnamed: List<LatLon>
        get() = plan?.takeIf { it.route === route }?.stages.orEmpty().dropLast(1).map { it.plan.places.last() }.filter { it.isUnnamed }.map { it.position }

    /** Les étapes correspondent aux points actuels : on peut agir sur leurs arrêts. */
    val upToDate: Boolean get() = stages.isNotEmpty() && plan?.stops == stops && plan.nights == nights
    val canSave: Boolean get() = upToDate && selected !in computing && !saving

    /** Points du parcours, sans numéro d'étape. */
    val pathMarkers: List<MapMarker>
        get() = stops.items.mapNotNull { stop ->
            val kind = when (stops.role(stop.id)) {
                StopRole.START -> MarkerKind.START
                StopRole.STEP -> MarkerKind.STEP
                StopRole.END -> MarkerKind.END
            }
            // Au même endroit que le départ, l'arrivée d'une balade le cacherait.
            stop.place?.takeUnless { loop && kind == MarkerKind.END }?.let { MapMarker(stop.id, it.position, kind) }
        }

    /** Étapes numérotées, et arrêts : leur identifiant est `STOP + rang`. */
    val stageMarkers: List<MapMarker>
        get() {
            val route = route ?: return emptyList()
            if (stages.isEmpty()) return emptyList()
            val numbers = stages.mapIndexedNotNull { i, s ->
                route.path.positionAt((s.plan.fromM + s.plan.toM) / 2)?.let { MapMarker(-100L - i, it, MarkerKind.STAGE, i + 1) }
            }
            val ends = stages.mapIndexed { i, s ->
                val last = i == stages.lastIndex
                MapMarker(STOP + i, s.plan.places.last().position, if (last) MarkerKind.END else MarkerKind.STEP, movable = !last)
            }
            return numbers + MapMarker(0, stages.first().plan.places.first().position, MarkerKind.START, movable = false) + if (loop) ends.dropLast(1) else ends
        }

    companion object {
        const val STOP = 1_000L
        const val DEFAULT_KM = 50
        const val STEP_KM = 5
        const val DEFAULT_LOOP_KM = 30
        val KM_RANGE = 10..200
    }
}

private data class DraftInputs(val session: Int, val waypoints: List<LatLon>?, val bike: BikeType?, val allowed: Boolean, val retry: Int)

@HiltViewModel
class JourneyDraftViewModel @Inject constructor(
    geocoder: Geocoder,
    locations: LocationSource,
    private val settings: ConsentStore,
    private val engine: RoutingEngine,
    private val catalog: ProfileCatalog,
    private val analyzer: RouteAnalyzer,
    private val bikeStore: BikeStore,
    private val store: JourneyStore,
    private val namer: StopNamer,
    private val loopFinder: LoopFinder,
) : ViewModel() {
    private var sessions = 0
    private var names = emptyMap<LatLon, String>()
    private var namesAllowed = false
    private val _state = MutableStateFlow(blank())
    val state: StateFlow<JourneyDraftState> = _state.asStateFlow()
    val search = PlaceSearch(viewModelScope, geocoder, locations, settings)
    private val retries = MutableStateFlow(0)
    private var mapCenter: LatLon? = null

    private fun blank() = JourneyDraftState(variants = catalog.variants, selected = catalog.variants.first(), bikes = catalog.bikes, session = ++sessions, names = names, namesAllowed = namesAllowed)

    init {
        start()
        viewModelScope.launch {
            combine(
                _state.map { Triple(it.session, it.stops.waypoints().takeIf { _ -> it.step == DraftStep.PATH || it.step == DraftStep.STAGES }, it.bike) }.distinctUntilChanged(),
                settings.consents.map { it.routing }.distinctUntilChanged(),
                retries,
            ) { (session, waypoints, bike), allowed, retry -> DraftInputs(session, waypoints, bike, allowed, retry) }.collectLatest(::compute)
        }
        // Les communes, quand le découpage ne bouge plus : moins de positions envoyées.
        viewModelScope.launch {
            settings.consents.map { it.stopNames }.distinctUntilChanged().collect { allowed ->
                namesAllowed = allowed
                _state.update { it.copy(namesAllowed = allowed) }
            }
        }
        viewModelScope.launch {
            _state.map { s -> if (s.namesAllowed && s.step == DraftStep.STAGES) s.unnamed else emptyList() }.distinctUntilChanged().collectLatest { stops ->
                val missing = stops.filter { it !in _state.value.names }
                if (missing.isEmpty()) return@collectLatest
                delay(NAMES_DELAY_MS)
                missing.forEach { stop ->
                    val name = namer.town(stop) ?: return@forEach
                    names = names + (stop to name)
                    _state.update { it.copy(names = it.names + (stop to name)) }
                }
            }
        }
        // Le découpage suit le tracé, les arrêts et la distance par jour ; un nouveau remplace celui en cours.
        viewModelScope.launch {
            _state.map { s -> listOf(s.route, s.stops, s.nights, s.kmPerDay, s.bike) }.distinctUntilChanged().collectLatest {
                val s = _state.value
                val plan = withContext(Dispatchers.Default) { s.split() }
                _state.update { if (it.stops == s.stops && it.nights == s.nights && it.kmPerDay == s.kmPerDay && it.route === s.route) it.copy(plan = plan) else it }
            }
        }
    }

    /** Voyage de A à B, ou balade qui revient à son départ. Le départ et les passages restent. */
    fun setLoop(loop: Boolean) = _state.update { s ->
        if (s.loop == loop) s else s.copy(loop = loop, stops = s.stops.set(s.stops.end.id, if (loop) s.stops.start.place else null))
    }

    fun setLoopKm(km: Int) = _state.update { it.copy(loopKm = km.coerceIn(JourneyDraftState.KM_RANGE)) }

    private var loopJob: Job? = null

    /** Cherche des boucles de la distance voulue depuis le départ. */
    fun findLoops() {
        loopJob?.cancel()
        val s = _state.value
        val start = s.stops.start.place ?: return
        val variant = s.selected ?: return
        val bike = s.bike ?: return
        _state.update { it.copy(step = DraftStep.LOOPS, loops = LoopsState.Searching) }
        loopJob = viewModelScope.launch {
            val allowed = settings.consents.first().routing
            _state.update { it.copy(routingAllowed = allowed) }
            if (!allowed) return@launch
            val found = try {
                val loops = loopFinder.find(start.position, s.loopKm * 1000.0, catalog.resolve(variant, bike))
                withContext(Dispatchers.Default) {
                    LoopsState.Found(loops.map { DraftLoop(it, TrackPath(it.track.points), summarize(it.track, variant, bike)) })
                }
            } catch (e: RoutingException) {
                LoopsState.Failed(e.message.orEmpty())
            }
            _state.update { it.copy(loops = found) }
        }
    }

    fun enableLoops() {
        viewModelScope.launch {
            settings.saveConsents(settings.consents.first().copy(routing = true))
            findLoops()
        }
    }

    /** Retour depuis le chemin : aux boucles proposées si l'une d'elles a été choisie, sinon aux points. */
    fun leavePath() = _state.update { s ->
        val start = s.stops.start.place
        if (s.loop && s.loops is LoopsState.Found && s.loops.loops.isNotEmpty() && start != null) {
            s.copy(step = DraftStep.LOOPS, stops = Stops.of(listOf(start, start), Stops.MAX_JOURNEY), nights = emptySet(), pinned = emptySet())
        } else {
            s.copy(step = DraftStep.POINTS)
        }
    }

    fun selectLoop(index: Int) = _state.update { s -> (s.loops as? LoopsState.Found)?.let { s.copy(loops = it.copy(selected = index)) } ?: s }

    /** Garde la boucle choisie : ses lieux de passage deviennent ceux de la balade. */
    fun useLoop() = _state.update { s ->
        val chosen = (s.loops as? LoopsState.Found)?.let { it.loops.getOrNull(it.selected) } ?: return@update s
        val start = s.stops.start.place ?: return@update s
        val stops = Stops.of(listOf(start) + chosen.loop.through.map(::mapPlace) + start, Stops.MAX_JOURNEY)
        s.copy(step = DraftStep.PATH, stops = stops, routes = emptyMap(), plan = null)
    }

    /** Depuis les points : le parcours, ou d'abord des boucles à choisir. */
    fun trace() {
        val s = _state.value
        if (s.loop && s.stops.items.size == 2) findLoops() else {
            // Des passages choisis à la main : « Retour » ne doit pas montrer d'anciennes boucles.
            _state.update { it.copy(loops = LoopsState.Searching) }
            goTo(DraftStep.PATH)
        }
    }

    /** Commence un nouveau voyage, ou prolonge un trajet : [first] en devient la première étape. */
    fun start(first: List<Place> = emptyList()) {
        search.reset()
        val stops = Stops.of(if (first.isEmpty()) emptyList() else first + null, Stops.MAX_JOURNEY)
        _state.value = blank().copy(stops = stops, nights = if (first.isEmpty()) emptySet() else setOf(stops.items[stops.items.lastIndex - 1].id))
        viewModelScope.launch {
            val id = bikeStore.bikeId.first()
            _state.update { s -> s.copy(bike = s.bike ?: catalog.bikes.find { it.id == id } ?: catalog.defaultBike) }
        }
    }

    /** Reprend un voyage enregistré, pour le découper autrement. Ses étapes ne doivent pas venir d'un fichier. */
    fun edit(journey: Journey) {
        val trips = journey.trips
        if (trips.isEmpty() || trips.any { it.imported }) return
        search.reset()
        val points = StagePlanner.points(trips)
        val stops = Stops.of(points.map { it.place }, Stops.MAX_JOURNEY)
        _state.value = blank().copy(
            step = DraftStep.STAGES,
            journey = journey,
            loop = journey.loop,
            stops = stops,
            nights = stops.items.filterIndexed { i, _ -> points[i].night }.map { it.id }.toSet(),
            selected = catalog.variants.find { it.id == trips.first().summary?.variantId } ?: catalog.variants.first(),
            bike = catalog.bikes.find { it.id == trips.first().bikeId } ?: catalog.defaultBike,
            kmPerDay = journey.kmPerDay ?: JourneyDraftState.DEFAULT_KM,
        )
    }

    private suspend fun compute(inputs: DraftInputs) {
        _state.update { it.copy(routingAllowed = inputs.allowed, computing = emptySet(), failures = emptyMap()) }
        val (_, waypoints, bike, allowed) = inputs
        if (waypoints == null || bike == null || !allowed) return
        _state.update { it.copy(computing = catalog.variants.toSet()) }
        coroutineScope {
            catalog.variants.forEach { variant ->
                launch {
                    val profile = catalog.resolve(variant, bike)
                    val result = try {
                        val track = engine.route(RouteRequest(waypoints, profile.name, profile.overrides))
                        withContext(Dispatchers.Default) { DraftRoute(track, TrackPath(track.points), summarize(track, variant, bike)) }
                    } catch (e: RoutingException) {
                        _state.update { it.copy(routes = it.routes - variant, computing = it.computing - variant, failures = it.failures + (variant to e.message.orEmpty())) }
                        return@launch
                    }
                    _state.update { it.copy(routes = it.routes + (variant to result), computing = it.computing - variant) }
                }
            }
        }
    }

    private fun summarize(track: RoutedTrack, variant: RouteVariant, bike: BikeType): TripSummary {
        val stats = analyzer.analyze(track, catalog.speeds(bike))
        return TripSummary(variant.id, stats.distanceM, stats.durationS, stats.elevation?.ascentM)
    }

    private fun JourneyDraftState.split(): DraftPlan? {
        val route = route ?: return null
        val bike = bike ?: return null
        val variant = selected ?: return null
        if (route.path.lengthM <= 0) return null
        if (loop && stops.items.size == 2) return null
        val points = stops.items.mapNotNull { stop -> stop.place?.let { JourneyPoint(it, stop.id in nights) } }
        if (points.size < 2) return null
        val stages = StagePlanner.plan(points, route.path, kmPerDay * 1000.0)
        return DraftPlan(route, stops, nights, stages.map { DraftStage(it, summarize(route.track.slice(route.path, it.fromM, it.toM), variant, bike)) })
    }

    // --- Points

    fun editPoint(id: Long) {
        search.reset()
        // Près des points déjà choisis, sinon de la dernière carte vue : un même nom existe souvent ailleurs.
        val items = _state.value.stops.items
        val index = items.indexOfFirst { it.id == id }
        val near = items.withIndex().filter { it.value.place != null }.minByOrNull { abs(it.index - index) }
        search.center = near?.value?.place?.position ?: mapCenter
        _state.update { it.copy(editing = id) }
    }

    /** Ajoute un lieu de passage avant l'arrivée et ouvre sa recherche. */
    fun addPoint() {
        if (!_state.value.stops.canAdd) return
        _state.update { it.copy(stops = it.stops.addStep()) }
        editPoint(_state.value.stops.items.let { it[it.lastIndex - 1].id })
    }

    fun removePoint(id: Long) = _state.update { it.copy(stops = it.stops.remove(id), nights = it.nights - id, pinned = it.pinned - id) }

    fun movePoint(from: Int, to: Int) = _state.update { it.copy(stops = it.stops.move(from, to)) }

    fun choose(place: Place) {
        search.reset()
        _state.update { s -> s.editing?.let { s.withPlace(it, place).copy(editing = null) } ?: s }
    }

    /** Referme la recherche ou la carte ; un lieu ajouté mais jamais choisi disparaît. */
    fun cancelPoint() {
        search.reset()
        _state.update { s ->
            val id = s.editing ?: s.picking
            val empty = id != null && s.stops.role(id) == StopRole.STEP && s.stops[id]?.place == null
            s.copy(editing = null, picking = null, stops = if (empty) s.stops.remove(id!!) else s.stops)
        }
    }

    fun pickOnMap() {
        search.reset()
        _state.update { it.copy(picking = it.editing, editing = null) }
    }

    fun confirmPick() {
        val center = mapCenter ?: return
        _state.update { s -> s.picking?.let { s.withPlace(it, mapPlace(center)).copy(picking = null) } ?: s }
    }

    fun useMyLocation() = search.locate(::choose)

    fun onMapMoved(center: LatLon) {
        mapCenter = center
        search.center = center
    }

    // --- Chemin

    fun goTo(step: DraftStep) = _state.update {
        when {
            step == DraftStep.POINTS -> it.copy(step = step)
            !it.complete -> it
            // Les points ont pu changer : l'ancien tracé tromperait.
            it.step == DraftStep.POINTS -> it.copy(step = step, routes = emptyMap(), plan = null)
            else -> it.copy(step = step)
        }
    }

    fun select(variant: RouteVariant) = _state.update { it.copy(selected = variant) }

    fun select(id: String) {
        catalog.variants.find { it.id == id }?.let(::select)
    }

    fun selectBike(bike: BikeType) = _state.update { it.copy(bike = bike) }

    fun retry() = retries.update { it + 1 }

    fun enableRouting() {
        viewModelScope.launch { settings.saveConsents(settings.consents.first().copy(routing = true)) }
    }

    /** Point du parcours qui suit [position] le long du tracé. */
    fun pointAfter(position: LatLon): Long? {
        val s = _state.value
        val at = s.route?.path?.nearest(position) ?: return null
        return s.pointAfter(at)
    }

    private fun JourneyDraftState.pointAfter(distanceM: Double): Long? {
        val path = route?.path ?: return null
        val known = stops.items.filter { it.place != null }
        val at = path.distancesOf(known.mapNotNull { it.place?.position })
        return known[(1 until known.lastIndex).firstOrNull { at[it] > distanceM } ?: known.lastIndex].id
    }

    /** Tracé tiré de [from] à [to] : le parcours passe par ce nouvel endroit. Relâché sur place, rien ne change. */
    fun pull(from: LatLon, to: LatLon) {
        val next = pointAfter(from)?.takeIf { from != to } ?: return
        _state.update { it.copy(stops = it.stops.insertBefore(next, mapPlace(to))) }
    }

    fun movePathPoint(id: Long, position: LatLon) = _state.update { it.withPlace(id, mapPlace(position)) }

    /** Le départ d'une balade est aussi son arrivée. */
    private fun JourneyDraftState.withPlace(id: Long, place: Place): JourneyDraftState {
        val changed = stops.set(id, place)
        return copy(stops = if (loop && id == stops.start.id) changed.set(stops.end.id, place) else changed)
    }

    // --- Étapes

    fun setKmPerDay(km: Int) = _state.update { it.copy(kmPerDay = km.coerceIn(JourneyDraftState.KM_RANGE)) }

    fun allowNames() {
        viewModelScope.launch { settings.saveConsents(settings.consents.first().copy(stopNames = true)) }
    }

    /** Lieu choisi pour la nuit à la fin de l'étape [index] : le parcours y passe, et l'arrêt devient fixe. */
    fun setNight(index: Int, place: Place) = _state.update { s ->
        val plan = s.stages.getOrNull(index)?.plan?.takeIf { s.upToDate && index < s.stages.lastIndex } ?: return@update s
        s.withoutNight(plan).withNight(place, plan.toM, pinned = false)
    }

    /** Un lieu de passage choisi reste sur le chemin si l'arrêt le quitte ; un ancien arrêt, non. */
    private fun JourneyDraftState.withoutNight(plan: StagePlan): JourneyDraftState {
        val id = plan.arrivalPoint?.let { stops.items.getOrNull(it)?.id }?.takeIf { it in nights } ?: return this
        return copy(stops = stops.remove(id), nights = nights - id, pinned = pinned - id)
    }

    /** Fixe l'arrêt où finit l'étape [index], ou le rend au découpage. */
    fun toggleNight(index: Int) = _state.update { s ->
        val plan = s.stages.getOrNull(index)?.plan?.takeIf { s.upToDate && index < s.stages.lastIndex } ?: return@update s
        val id = plan.arrivalPoint?.let { s.stops.items.getOrNull(it)?.id }
        when {
            id == null -> s.withNight(plan.places.last(), plan.toM, pinned = true)
            id !in s.nights -> s.copy(nights = s.nights + id)
            id in s.pinned -> s.copy(stops = s.stops.remove(id), nights = s.nights - id, pinned = s.pinned - id)
            else -> s.copy(nights = s.nights - id)
        }
    }

    /**
     * Déplace l'arrêt où finit l'étape [index]. Le long du tracé, à [toleranceM] près, seule la coupure change ; à l'écart, le
     * parcours y passe. L'arrêt devient fixe.
     */
    fun moveNight(index: Int, position: LatLon, toleranceM: Double) = _state.update { s ->
        val plan = s.stages.getOrNull(index)?.plan?.takeIf { s.upToDate && index < s.stages.lastIndex }
        val path = s.route?.path
        val near = path?.nearest(position)
        if (plan == null || path == null || near == null) return@update s.copy(revision = s.revision + 1)
        val onPath = StagePlanner.distance(checkNotNull(path.positionAt(near)), position) <= toleranceM
        val base = s.withoutNight(plan)
        val moved = if (onPath) base.withNight(StagePlanner.stopAt(path, near), near, pinned = true) else base.withNight(mapPlace(position), plan.toM, pinned = false)
        moved.copy(revision = s.revision + 1)
    }

    private fun JourneyDraftState.withNight(place: Place, atM: Double, pinned: Boolean): JourneyDraftState {
        val next = pointAfter(atM) ?: return this
        val added = stops.insertBefore(next, place)
        val id = added.items.find { it.id !in stops.items.map(Stop::id) }?.id ?: return this
        return copy(stops = added, nights = nights + id, pinned = if (pinned) this.pinned + id else this.pinned)
    }

    /** Enregistre le voyage, découpé ou d'un seul tenant ; [onSaved] reçoit son identifiant. */
    fun save(onSaved: (Long) -> Unit) {
        val s = _state.value
        val bike = s.bike ?: return
        val route = s.route ?: return
        if (s.saving || s.selected in s.computing) return
        val whole = s.step == DraftStep.PATH
        if (!whole && !s.canSave) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val old = s.journey?.trips.orEmpty()
            val parts = if (whole) {
                listOf(Trip(0, "", s.stops.items.mapNotNull { it.place }, bike.id, route.summary, arrival = StopKind.VIA))
            } else {
                s.stages.map { Trip(0, "", it.plan.places, bike.id, it.summary, arrival = it.plan.arrival) }
            }
            // Les étapes gardent leur identifiant par rang, et leur nom si elles vont toujours d'un même lieu à l'autre.
            // Les arrêts pas encore nommés le sont maintenant, si l'accord est donné.
            val named = namer.name(parts).mapIndexed { i, trip ->
                val same = old.find { it.places.first() == trip.places.first() && it.places.last() == trip.places.last() }
                trip.copy(id = old.getOrNull(i)?.id ?: 0, name = same?.name ?: if (s.loop && parts.size == 1) loopName(trip.places) else stageName(trip.places))
            }
            val stages = if (old.isEmpty()) named else StagePlanner.carryNotes(old, named)
            val km = s.kmPerDay.takeUnless { whole }
            val id = if (s.journey == null) {
                store.create(s.stops.items.mapNotNull { it.place }.let { if (s.loop) loopName(it) else stageName(it) }, stages, km)
            } else {
                store.replaceStages(s.journey.id, stages, km)
                s.journey.id
            }
            _state.update { it.copy(saving = false) }
            onSaved(id)
        }
    }

    private companion object {
        const val NAMES_DELAY_MS = 600L
    }
}

/** Nom proposé pour une balade. */
internal fun loopName(places: List<Place>) = "Balade depuis ${places.first().title}"
