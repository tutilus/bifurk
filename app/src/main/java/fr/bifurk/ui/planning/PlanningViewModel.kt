package fr.bifurk.ui.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.bifurk.data.geocoding.Geocoder
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

data class PlanningUiState(
    val start: Place? = null,
    val end: Place? = null,
    /** Champ en cours d'édition ; `null` quand le panneau est replié. */
    val editing: Endpoint? = null,
    val query: String = "",
    val search: SearchState = SearchState.TooShort,
    val geocodingAllowed: Boolean = false,
) {
    fun placeOf(endpoint: Endpoint) = if (endpoint == Endpoint.START) start else end
}

@HiltViewModel
class PlanningViewModel @Inject constructor(
    private val geocoder: Geocoder,
    private val settings: ConsentStore,
) : ViewModel() {

    private val _state = MutableStateFlow(PlanningUiState())
    val state: StateFlow<PlanningUiState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var mapCenter: LatLon? = null

    init {
        viewModelScope.launch {
            settings.consents.collect { c -> _state.update { it.copy(geocodingAllowed = c.geocoding) } }
        }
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
