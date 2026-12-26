package fr.bifurk.ui.poi

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.bifurk.analysis.Corridor
import fr.bifurk.analysis.DryStretch
import fr.bifurk.analysis.dryStretches
import fr.bifurk.data.poi.PoiStore
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.data.settings.PoiPreferences
import fr.bifurk.data.settings.PoiPreferencesStore
import fr.bifurk.model.LatLon
import fr.bifurk.model.PoiCategory
import fr.bifurk.model.RoutePoi
import fr.bifurk.model.RoutedTrack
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
import java.io.IOException
import javax.inject.Inject

sealed interface PoiStatus {
    /** Masqués, ou pas de trajet. */
    data object Hidden : PoiStatus

    /** @property downloading premier téléchargement, avant toute recherche. */
    data class Loading(val downloading: Boolean) : PoiStatus
    data class Ready(val radiusM: Int) : PoiStatus
    data class Failed(val message: String) : PoiStatus
}

/** Portions sans eau potable à moins de [radiusM] mètres du trajet. */
data class WaterAlert(val stretches: List<DryStretch>, val radiusM: Int)

data class PoiUiState(
    val status: PoiStatus = PoiStatus.Hidden,
    val pois: List<RoutePoi> = emptyList(),
    val selected: RoutePoi? = null,
    /** Accord demandé avant le premier téléchargement. */
    val asking: Boolean = false,
    /** Présente dès que le fichier est sur le téléphone, même si les points sont masqués sur la carte. */
    val water: WaterAlert? = null,
    /** Aucun camping à moins de ce nombre de kilomètres de l'arrivée ; `null` s'il n'y a rien à signaler. */
    val noCampsiteKm: Int? = null,
) {
    val shown get() = status != PoiStatus.Hidden
}

private data class PoiInputs(val track: RoutedTrack?, val preferences: PoiPreferences, val allowed: Boolean)

/** Points d'intérêt autour de la variante sélectionnée. */
@HiltViewModel
class PoiViewModel @Inject constructor(
    private val store: PoiStore,
    private val preferences: PoiPreferencesStore,
    private val consents: ConsentStore,
) : ViewModel() {

    private val _state = MutableStateFlow(PoiUiState())
    val state: StateFlow<PoiUiState> = _state.asStateFlow()

    private val track = MutableStateFlow<RoutedTrack?>(null)
    private val retries = MutableStateFlow(0)

    init {
        viewModelScope.launch {
            combine(
                track,
                preferences.poiPreferences.distinctUntilChanged(),
                consents.consents.map { it.poi }.distinctUntilChanged(),
                retries,
            ) { track, preferences, allowed, _ -> PoiInputs(track, preferences, allowed) }
                .collectLatest(::refresh)
        }
    }

    private suspend fun refresh(inputs: PoiInputs) {
        val track = inputs.track?.points.orEmpty()
        val age = store.age()
        if (!inputs.preferences.shown || track.isEmpty() || (age == null && !inputs.allowed)) {
            _state.update { it.copy(status = PoiStatus.Hidden, pois = emptyList(), selected = null) }
            if (track.isNotEmpty() && age != null) checkAlerts(inputs)
            return
        }
        _state.update { it.copy(status = PoiStatus.Loading(downloading = age == null), pois = emptyList(), selected = null) }
        if (age == null) {
            try {
                store.download()
            } catch (e: IOException) {
                fail("Téléchargement des points d'intérêt impossible. Vérifiez la connexion, puis réessayez.")
                return
            }
        }
        search(inputs)
        // Fichier déjà présent : on s'en sert tout de suite, et sa mise à jour se fait sans rien bloquer.
        if (age != null && age > MAX_AGE_MS && inputs.allowed) {
            try {
                store.download()
            } catch (e: IOException) {
                return
            }
            search(inputs)
        }
    }

    private suspend fun search(inputs: PoiInputs) {
        val radius = inputs.preferences.radiusM
        val categories = store.categories.filter { it.id !in inputs.preferences.hidden }.toSet()
        try {
            val found = store.around(inputs.track!!.points, radius, categories)
            _state.update { s -> s.copy(status = PoiStatus.Ready(radius), pois = found, selected = s.selected?.takeIf { it in found }) }
        } catch (e: IOException) {
            fail("Points d'intérêt illisibles. Réessayez.")
            return
        }
        checkAlerts(inputs)
    }

    private suspend fun checkAlerts(inputs: PoiInputs) {
        checkWater(inputs)
        checkCampsite(inputs)
    }

    /**
     * Seulement pour un long trajet qui ne revient pas à son départ : sinon, on dort chez soi. Un fichier antérieur aux
     * campings ne permet pas de conclure.
     */
    private suspend fun checkCampsite(inputs: PoiInputs) {
        val km = inputs.preferences.campsiteKm
        val category = store.categories.find { it.id == PoiCategory.CAMPSITE }
        val track = inputs.track!!
        val start = track.points.first().let { LatLon(it.lat, it.lon) }
        val end = track.points.last().let { LatLon(it.lat, it.lon) }
        val relevant = km > 0 && track.lengthM >= CAMPSITE_MIN_TRIP_M && Corridor.around(end, km * 1_000.0).locate(start) == null
        val missing = try {
            relevant && category != null && store.hasNear(end, km * 1_000, category) == false
        } catch (e: IOException) {
            false
        }
        _state.update { it.copy(noCampsiteKm = km.takeIf { missing }) }
    }

    /** Un fichier illisible n'est signalé que si l'on affiche les points : sans lui, il n'y a pas d'alerte. */
    private suspend fun checkWater(inputs: PoiInputs) {
        val (radius, gapKm) = inputs.preferences.run { radiusM to waterGapKm }
        val category = store.categories.find { it.id == PoiCategory.WATER }
        val stretches = if (gapKm == 0 || category == null) {
            emptyList()
        } else {
            try {
                val track = inputs.track!!
                dryStretches(store.passes(track.points, radius, category), track.lengthM.toDouble(), gapKm * 1_000.0)
            } catch (e: IOException) {
                emptyList()
            }
        }
        _state.update { it.copy(water = if (stretches.isEmpty()) null else WaterAlert(stretches, radius)) }
    }

    private fun fail(message: String) =
        _state.update { it.copy(status = PoiStatus.Failed(message), pois = emptyList(), selected = null) }

    fun setTrack(track: RoutedTrack?) {
        // L'alerte d'une variante ne doit pas rester sous une autre.
        if (track != this.track.value) _state.update { it.copy(water = null, noCampsiteKm = null) }
        this.track.value = track
    }

    /** Affiche ou masque ; demande l'accord s'il faut d'abord télécharger le fichier. */
    fun toggle() {
        viewModelScope.launch {
            when {
                _state.value.shown -> setShown(false)
                store.age() == null && !consents.consents.first().poi -> _state.update { it.copy(asking = true) }
                else -> setShown(true)
            }
        }
    }

    fun acceptDownload() {
        _state.update { it.copy(asking = false) }
        viewModelScope.launch {
            consents.saveConsents(consents.consents.first().copy(poi = true))
            setShown(true)
        }
    }

    fun refuseDownload() = _state.update { it.copy(asking = false) }

    /** Un fichier illisible est remplacé, si l'accord est donné. */
    fun retry() {
        viewModelScope.launch {
            if (store.age() != null && consents.consents.first().poi) {
                _state.update { it.copy(status = PoiStatus.Loading(downloading = true)) }
                try {
                    store.download()
                } catch (e: IOException) {
                    fail("Téléchargement des points d'intérêt impossible. Vérifiez la connexion, puis réessayez.")
                    return@launch
                }
            }
            retries.update { it + 1 }
        }
    }

    /** @param index place du point dans [PoiUiState.pois]. */
    fun select(index: Int) = _state.update { it.copy(selected = it.pois.getOrNull(index)) }

    fun closeCard() = _state.update { it.copy(selected = null) }

    private suspend fun setShown(shown: Boolean) = preferences.updatePoiPreferences { it.copy(shown = shown) }

    companion object {
        const val MAX_AGE_MS = 7 * 24 * 3_600_000L
        const val CAMPSITE_MIN_TRIP_M = 50_000
    }
}
