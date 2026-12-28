package fr.bifurk.ui.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.bifurk.analysis.StagePlanner
import fr.bifurk.analysis.TrackPath
import fr.bifurk.data.geocoding.Geocoder
import fr.bifurk.data.location.LocationSource
import fr.bifurk.data.poi.PoiStore
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.PoiCategory
import fr.bifurk.model.Stay
import fr.bifurk.model.TrackPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

/** @property fromStopM distance à l'arrêt actuel ; [fromRouteM] : écart avec le parcours, à vol d'oiseau. */
data class Campsite(val place: Place, val fromStopM: Double, val fromRouteM: Double?)

sealed interface CampsitesState {
    data object Loading : CampsitesState

    /** Le fichier des points d'intérêt n'est pas sur le téléphone ; [failed] : son téléchargement a échoué. */
    data class NeedsFile(val failed: Boolean = false) : CampsitesState

    /** Fichier antérieur aux campings. */
    data object Outdated : CampsitesState
    data class Ready(val campsites: List<Campsite>) : CampsitesState
}

/** Lieux où finir une étape : campings proches, adresse ou point de la carte. */
@HiltViewModel
class StayViewModel @Inject constructor(
    private val pois: PoiStore,
    private val consents: ConsentStore,
    geocoder: Geocoder,
    locations: LocationSource,
) : ViewModel() {
    val search = PlaceSearch(viewModelScope, geocoder, locations, consents)
    private val _campsites = MutableStateFlow<CampsitesState>(CampsitesState.Loading)
    val campsites: StateFlow<CampsitesState> = _campsites.asStateFlow()
    private var job: Job? = null
    private var stop = LatLon(0.0, 0.0)
    private var path: TrackPath? = null

    /** @param path tracé des étapes voisines, s'il est connu. */
    fun open(stop: LatLon, path: TrackPath?) {
        this.stop = stop
        this.path = path
        search.reset()
        search.center = stop
        load()
    }

    private fun load() {
        job?.cancel()
        _campsites.value = CampsitesState.Loading
        job = viewModelScope.launch {
            _campsites.value = try {
                if (pois.age() == null) CampsitesState.NeedsFile() else find()
            } catch (_: IOException) {
                CampsitesState.NeedsFile(failed = true)
            }
        }
    }

    private suspend fun find(): CampsitesState {
        val category = pois.categories.find { it.id == PoiCategory.CAMPSITE } ?: return CampsitesState.Outdated
        if (pois.hasNear(stop, RADIUS_M, category) == null) return CampsitesState.Outdated
        val here = TrackPoint(stop.lat, stop.lon, null)
        val found = pois.around(listOf(here, here), RADIUS_M, setOf(category)).map { hit ->
            val position = hit.poi.position
            val onRoute = path?.let { p -> p.nearest(position)?.let(p::positionAt) }
            Campsite(Place(hit.poi.title, "", position, Stay.CAMPSITE), hit.gapM, onRoute?.let { StagePlanner.distance(it, position) })
        }
        return CampsitesState.Ready(found.sortedBy { it.fromStopM }.take(MAX))
    }

    /** Télécharge les points d'intérêt de France, ce qui vaut accord. */
    fun download() {
        job?.cancel()
        _campsites.value = CampsitesState.Loading
        job = viewModelScope.launch {
            _campsites.value = try {
                consents.saveConsents(consents.consents.first().copy(poi = true))
                pois.download()
                find()
            } catch (_: IOException) {
                CampsitesState.NeedsFile(failed = true)
            }
        }
    }

    private companion object {
        const val RADIUS_M = 15_000
        const val MAX = 12
    }
}
