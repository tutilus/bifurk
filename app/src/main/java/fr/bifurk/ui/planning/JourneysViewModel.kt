package fr.bifurk.ui.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.bifurk.data.export.GpxFile
import fr.bifurk.data.export.GpxFiles
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.data.trips.JourneyExporter
import fr.bifurk.data.trips.JourneyStore
import fr.bifurk.data.trips.TripRouteException
import fr.bifurk.data.trips.TripRouter
import fr.bifurk.data.trips.withPlaces
import fr.bifurk.analysis.StagePlanner
import fr.bifurk.model.Journey
import fr.bifurk.model.Place
import fr.bifurk.model.Trip
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

sealed interface JourneyExportState {
    data object Idle : JourneyExportState

    /** @property done nombre de trajets prêts. */
    data class Working(val done: Int) : JourneyExportState
    data object Saved : JourneyExportState
    data class ReadyToShare(val uris: List<String>) : JourneyExportState
    data class Failed(val message: String) : JourneyExportState
}

/** Voyages enregistrés. Un nom vide est ignoré. */
@HiltViewModel
class JourneysViewModel @Inject constructor(
    private val store: JourneyStore,
    private val exporter: JourneyExporter,
    private val gpxFiles: GpxFiles,
    private val router: TripRouter,
    private val consents: ConsentStore,
) : ViewModel() {
    private val _export = MutableStateFlow<JourneyExportState>(JourneyExportState.Idle)
    val export: StateFlow<JourneyExportState> = _export.asStateFlow()

    private val _canAddPois = MutableStateFlow(false)
    val canAddPois: StateFlow<Boolean> = _canAddPois.asStateFlow()
    private var exportJob: Job? = null

    val journeys: StateFlow<List<Journey>> = store.journeys.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val stopNamesAllowed: StateFlow<Boolean> = consents.consents.map { it.stopNames }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun allowStopNames(then: () -> Unit) {
        viewModelScope.launch {
            consents.saveConsents(consents.consents.first().copy(stopNames = true))
            then()
        }
    }

    /** @param tripId trajet à y mettre aussitôt */
    fun create(name: String, tripId: Long? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = store.create(name.trim())
            if (tripId != null) store.assign(tripId, id)
        }
    }

    fun rename(id: Long, name: String) {
        if (name.isNotBlank()) viewModelScope.launch { store.rename(id, name.trim()) }
    }

    /** Une remarque vide efface la précédente. */
    fun setNote(id: Long, note: String) {
        viewModelScope.launch { store.setNote(id, note.trim()) }
    }

    fun setArchived(id: Long, archived: Boolean) {
        viewModelScope.launch { store.setArchived(id, archived) }
    }

    fun delete(id: Long, withTrips: Boolean) {
        viewModelScope.launch { store.delete(id, withTrips) }
    }

    fun assign(tripId: Long, journeyId: Long?) {
        viewModelScope.launch { store.assign(tripId, journeyId) }
    }

    /**
     * Enregistre les points de l'étape [stage] changés sur l'écran principal, et raccorde ses voisines : elles finissent et
     * partent toujours au même endroit qu'elle. Une voisine impossible à calculer garde ses points, sans chiffres.
     *
     * @param stage étape telle qu'elle était enregistrée, avant [places].
     */
    fun joinNeighbours(journey: Journey, stage: Trip, places: List<Place>) {
        val i = journey.trips.indexOfFirst { it.id == stage.id }
        if (i < 0) return
        val before = (journey.trips.getOrNull(i - 1) ?: journey.trips.last().takeIf { journey.loop && it.id != stage.id })?.takeIf { StagePlanner.joined(it, stage) && it.places.last() != places.first() }
            ?.let { it.withPlaces(it.places.dropLast(1) + places.first()) }
        val after = (journey.trips.getOrNull(i + 1) ?: journey.trips.first().takeIf { journey.loop && it.id != stage.id })?.takeIf { StagePlanner.joined(stage, it) && it.places.first() != places.last() }
            ?.let { it.withPlaces(listOf(places.last()) + it.places.drop(1)) }
        viewModelScope.launch {
            listOfNotNull(before, after).filterNot { it.imported }.forEach { trip ->
                val ready = try {
                    router.recomputed(trip)
                } catch (_: TripRouteException) {
                    trip.copy(summary = null)
                }
                store.replaceStage(ready)
            }
        }
    }

    fun move(tripId: Long, offset: Int) {
        viewModelScope.launch { store.move(tripId, offset) }
    }

    fun prepareExport() {
        viewModelScope.launch { _canAddPois.value = exporter.canAddPois() }
    }

    /** @param folder dossier choisi par l'utilisateur. */
    fun saveGpx(journey: Journey, folder: String, withPois: Boolean, withStays: Boolean) = export(journey, withPois, withStays) {
        gpxFiles.saveAll(folder, it)
        JourneyExportState.Saved
    }

    fun shareGpx(journey: Journey, withPois: Boolean, withStays: Boolean) = export(journey, withPois, withStays) { JourneyExportState.ReadyToShare(gpxFiles.shareAll(it)) }

    fun shareFailed() {
        _export.value = JourneyExportState.Failed("Aucune application ne peut recevoir ces fichiers.")
    }

    fun closeExport() {
        exportJob?.cancel()
        _export.value = JourneyExportState.Idle
    }

    private fun export(journey: Journey, withPois: Boolean, withStays: Boolean, write: suspend (List<GpxFile>) -> JourneyExportState) {
        exportJob?.cancel()
        _export.value = JourneyExportState.Working(0)
        exportJob = viewModelScope.launch {
            _export.value = try {
                write(exporter.export(journey, withPois, withStays) { _export.value = JourneyExportState.Working(it) })
            } catch (e: TripRouteException) {
                JourneyExportState.Failed(e.message.orEmpty())
            } catch (e: IOException) {
                JourneyExportState.Failed("Impossible d'écrire les fichiers. Vérifiez l'espace libre ou choisissez un autre dossier.")
            }
        }
    }
}
