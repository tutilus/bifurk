package fr.bifurk.ui.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.bifurk.data.export.GpxFile
import fr.bifurk.data.export.GpxFiles
import fr.bifurk.data.trips.JourneyExportException
import fr.bifurk.data.trips.JourneyExporter
import fr.bifurk.data.trips.JourneyStore
import fr.bifurk.model.Journey
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

/** Voyages de « Mes trajets ». Un nom vide est ignoré. */
@HiltViewModel
class JourneysViewModel @Inject constructor(
    private val store: JourneyStore,
    private val exporter: JourneyExporter,
    private val gpxFiles: GpxFiles,
) : ViewModel() {
    private val _export = MutableStateFlow<JourneyExportState>(JourneyExportState.Idle)
    val export: StateFlow<JourneyExportState> = _export.asStateFlow()

    private val _canAddPois = MutableStateFlow(false)
    val canAddPois: StateFlow<Boolean> = _canAddPois.asStateFlow()
    private var exportJob: Job? = null

    val journeys: StateFlow<List<Journey>> = store.journeys.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** @param tripId trajet à y mettre aussitôt. */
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

    fun setArchived(id: Long, archived: Boolean) {
        viewModelScope.launch { store.setArchived(id, archived) }
    }

    fun delete(id: Long, withTrips: Boolean) {
        viewModelScope.launch { store.delete(id, withTrips) }
    }

    fun assign(tripId: Long, journeyId: Long?) {
        viewModelScope.launch { store.assign(tripId, journeyId) }
    }

    fun move(tripId: Long, offset: Int) {
        viewModelScope.launch { store.move(tripId, offset) }
    }

    fun prepareExport() {
        viewModelScope.launch { _canAddPois.value = exporter.canAddPois() }
    }

    /** @param folder dossier choisi par l'utilisateur. */
    fun saveGpx(journey: Journey, folder: String, withPois: Boolean) = export(journey, withPois) {
        gpxFiles.saveAll(folder, it)
        JourneyExportState.Saved
    }

    fun shareGpx(journey: Journey, withPois: Boolean) = export(journey, withPois) { JourneyExportState.ReadyToShare(gpxFiles.shareAll(it)) }

    fun shareFailed() {
        _export.value = JourneyExportState.Failed("Aucune application ne peut recevoir ces fichiers.")
    }

    fun closeExport() {
        exportJob?.cancel()
        _export.value = JourneyExportState.Idle
    }

    private fun export(journey: Journey, withPois: Boolean, write: suspend (List<GpxFile>) -> JourneyExportState) {
        exportJob?.cancel()
        _export.value = JourneyExportState.Working(0)
        exportJob = viewModelScope.launch {
            _export.value = try {
                write(exporter.export(journey, withPois) { _export.value = JourneyExportState.Working(it) })
            } catch (e: JourneyExportException) {
                JourneyExportState.Failed(e.message.orEmpty())
            } catch (e: IOException) {
                JourneyExportState.Failed("Impossible d'écrire les fichiers. Vérifiez l'espace libre ou choisissez un autre dossier.")
            }
        }
    }
}
