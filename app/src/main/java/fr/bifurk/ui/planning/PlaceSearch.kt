package fr.bifurk.ui.planning

import fr.bifurk.data.geocoding.Geocoder
import fr.bifurk.data.location.LocationException
import fr.bifurk.data.location.LocationSource
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

data class PlaceSearchState(
    val query: String = "",
    val search: SearchState = SearchState.TooShort,
    val location: LocationState = LocationState.Idle,
    val allowed: Boolean = false,
)

/** Recherche d'un lieu pour [SearchPanel] : autocomplétion et position actuelle. */
class PlaceSearch(
    private val scope: CoroutineScope,
    private val geocoder: Geocoder,
    private val locations: LocationSource,
    private val settings: ConsentStore,
) {
    private val _state = MutableStateFlow(PlaceSearchState())
    val state: StateFlow<PlaceSearchState> = _state.asStateFlow()
    private var searchJob: Job? = null
    private var locationJob: Job? = null

    /** Oriente les résultats. */
    var center: LatLon? = null

    init {
        scope.launch { settings.consents.collect { c -> _state.update { it.copy(allowed = c.geocoding) } } }
    }

    fun reset() {
        searchJob?.cancel()
        locationJob?.cancel()
        _state.update { PlaceSearchState(allowed = it.allowed) }
    }

    /** La recherche part peu après la dernière frappe. */
    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        launchSearch(PlanningViewModel.DEBOUNCE_MS)
    }

    fun searchNow() = launchSearch(0)

    /** À appeler une fois l'autorisation Android demandée ; un refus donne un message. */
    fun locate(onFound: (Place) -> Unit) {
        locationJob?.cancel()
        locationJob = scope.launch {
            _state.update { it.copy(location = LocationState.Locating) }
            try {
                val place = Place("Ma position", "", locations.current())
                _state.update { it.copy(location = LocationState.Idle) }
                onFound(place)
            } catch (e: LocationException) {
                _state.update { it.copy(location = LocationState.Failed(e.message.orEmpty())) }
            }
        }
    }

    fun enable() {
        scope.launch {
            settings.saveConsents(settings.consents.first().copy(geocoding = true))
            _state.update { it.copy(allowed = true) }
            searchNow()
        }
    }

    private fun launchSearch(wait: Long) {
        searchJob?.cancel()
        val q = _state.value.query.trim()
        if (q.length < PlanningViewModel.MIN_QUERY_LENGTH || !_state.value.allowed) {
            _state.update { it.copy(search = SearchState.TooShort) }
            return
        }
        searchJob = scope.launch {
            delay(wait)
            _state.update { it.copy(search = SearchState.Loading) }
            val result = try {
                geocoder.search(q, near = center).let { if (it.isEmpty()) SearchState.NoResult else SearchState.Results(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                SearchState.Failed("Recherche impossible. Vérifiez la connexion, puis réessayez.")
            }
            _state.update { if (it.query.trim() == q) it.copy(search = result) else it }
        }
    }
}
