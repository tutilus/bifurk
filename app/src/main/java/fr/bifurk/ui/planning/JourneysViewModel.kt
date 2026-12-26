package fr.bifurk.ui.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.bifurk.data.trips.JourneyStore
import fr.bifurk.model.Journey
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Voyages de « Mes trajets ». Un nom vide est ignoré. */
@HiltViewModel
class JourneysViewModel @Inject constructor(private val store: JourneyStore) : ViewModel() {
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
}
