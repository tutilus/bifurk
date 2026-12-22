package fr.bifurk.ui.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.bifurk.analysis.RouteAnalyzer
import fr.bifurk.data.geocoding.Geocoder
import fr.bifurk.data.routing.ProfileCatalog
import fr.bifurk.data.routing.RoutingEngine
import fr.bifurk.data.routing.RoutingException
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.data.settings.RoutingServerStore
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RouteStats
import fr.bifurk.model.RouteVariant
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

/** Extrémité du trajet en cours de saisie. Les étapes intermédiaires viendront au jalon 2. */
enum class Endpoint { START, END }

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

data class VariantRoute(val variant: RouteVariant, val state: VariantState)

sealed interface VariantState {
    data object Loading : VariantState
    data class Ready(val track: RoutedTrack, val stats: RouteStats) : VariantState
    data class Failed(val message: String, val settingsHint: Boolean) : VariantState
}

data class PlanningUiState(
    val start: Place? = null,
    val end: Place? = null,
    /** Champ en cours d'édition ; `null` quand le panneau est replié. */
    val editing: Endpoint? = null,
    val query: String = "",
    val search: SearchState = SearchState.TooShort,
    val geocodingAllowed: Boolean = false,
    val route: RouteState = RouteState.Idle,
    /** Variante mise en avant ; conservée d'un calcul à l'autre. */
    val selectedVariant: RouteVariant? = null,
    val coloring: RouteColoring = RouteColoring.CYCLING,
) {
    /** Résultat de la variante sélectionnée, s'il est déjà calculé. */
    val selectedRoute: VariantState.Ready?
        get() = (route as? RouteState.Variants)?.items?.find { it.variant == selectedVariant }
            ?.state as? VariantState.Ready

    /** Variantes déjà calculées, sélectionnée comprise. */
    val readyRoutes: List<Pair<RouteVariant, VariantState.Ready>>
        get() = (route as? RouteState.Variants)?.items.orEmpty()
            .mapNotNull { item -> (item.state as? VariantState.Ready)?.let { item.variant to it } }

    fun placeOf(endpoint: Endpoint) = if (endpoint == Endpoint.START) start else end
}

@HiltViewModel
class PlanningViewModel @Inject constructor(
    private val geocoder: Geocoder,
    private val settings: ConsentStore,
    private val servers: RoutingServerStore,
    private val engine: RoutingEngine,
    private val catalog: ProfileCatalog,
    private val analyzer: RouteAnalyzer,
) : ViewModel() {

    private val _state = MutableStateFlow(PlanningUiState(selectedVariant = catalog.variants.first()))
    val state: StateFlow<PlanningUiState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var mapCenter: LatLon? = null
    private val retries = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            settings.consents.collect { c -> _state.update { it.copy(geocodingAllowed = c.geocoding) } }
        }
        // Recalcul dès que le départ, l'arrivée, le consentement ou le serveur changent ; un nouveau
        // calcul annule le précédent.
        viewModelScope.launch {
            combine(
                _state.map { it.start?.position to it.end?.position }.distinctUntilChanged(),
                settings.consents.map { it.routing }.distinctUntilChanged(),
                servers.routingServer.distinctUntilChanged(),
                retries,
            ) { ends, allowed, server, _ -> Triple(ends, allowed, server.isConfigured) }
                .collectLatest { (ends, allowed, configured) ->
                    val (from, to) = ends
                    when {
                        from == null || to == null -> showRoute(RouteState.Idle)
                        !allowed -> showRoute(RouteState.NeedsConsent)
                        !configured -> showRoute(RouteState.NeedsServer)
                        else -> computeVariants(from, to)
                    }
                }
        }
    }

    private fun showRoute(route: RouteState) = _state.update { it.copy(route = route) }

    /** Calcule toutes les variantes en parallèle ; chacune s'affiche dès qu'elle est prête. */
    private suspend fun computeVariants(from: LatLon, to: LatLon) = coroutineScope {
        showRoute(RouteState.Variants(catalog.variants.map { VariantRoute(it, VariantState.Loading) }))
        catalog.variants.forEach { variant ->
            launch {
                val result = compute(from, to, variant)
                _state.update { s ->
                    val current = s.route as? RouteState.Variants ?: return@update s
                    s.copy(route = RouteState.Variants(current.items.map { if (it.variant == variant) it.copy(state = result) else it }))
                }
            }
        }
    }

    // Vélo par défaut du catalogue, en attendant le choix du type de vélo (tâche 2.2).
    private suspend fun compute(from: LatLon, to: LatLon, variant: RouteVariant): VariantState = try {
        val bike = catalog.defaultBike
        val profile = catalog.resolve(variant, bike)
        val track = engine.route(RouteRequest(listOf(from, to), profile.name, profile.overrides))
        VariantState.Ready(track, analyzer.analyze(track, catalog.speeds(bike)))
    } catch (e: CancellationException) {
        throw e
    } catch (e: RoutingException) {
        VariantState.Failed(
            e.message.orEmpty(),
            settingsHint = e is RoutingException.Unauthorized || e is RoutingException.NotConfigured,
        )
    }

    fun selectVariant(variant: RouteVariant) = _state.update { it.copy(selectedVariant = variant) }

    /** Appui sur un tracé de la carte. */
    fun selectVariant(id: String) {
        catalog.variants.find { it.id == id }?.let(::selectVariant)
    }

    fun setColoring(coloring: RouteColoring) = _state.update { it.copy(coloring = coloring) }

    fun retryRoute() = retries.update { it + 1 }

    fun enableRouting() {
        viewModelScope.launch { settings.saveConsents(settings.consents.first().copy(routing = true)) }
    }

    fun edit(endpoint: Endpoint) {
        searchJob?.cancel()
        _state.update { it.copy(editing = endpoint, query = "", search = SearchState.TooShort) }
    }

    fun cancelEdit() {
        searchJob?.cancel()
        _state.update { it.copy(editing = null, query = "", search = SearchState.TooShort) }
    }

    /** Autocomplétion : la recherche part [DEBOUNCE_MS] après la dernière frappe. */
    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        launchSearch(query, DEBOUNCE_MS)
    }

    /** Touche « Rechercher » du clavier : pas d'attente. */
    fun searchNow() = launchSearch(_state.value.query, 0)

    fun select(place: Place) {
        searchJob?.cancel()
        _state.update { s ->
            when (s.editing) {
                Endpoint.START -> s.copy(start = place)
                Endpoint.END -> s.copy(end = place)
                null -> s
            }.copy(editing = null, query = "", search = SearchState.TooShort)
        }
    }

    fun clear(endpoint: Endpoint) = _state.update {
        if (endpoint == Endpoint.START) it.copy(start = null) else it.copy(end = null)
    }

    fun swap() = _state.update { it.copy(start = it.end, end = it.start) }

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
