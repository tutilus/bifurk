package fr.bifurk.data.trips

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.Stay
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject

/**
 * Trajet affiché, enregistré ou non.
 *
 * @property places `null` pour un point pas encore choisi ;
 * @property tripId trajet enregistré dont il vient, s'il y en a un ;
 * @property variantId variante sélectionnée.
 */
data class CurrentTrip(val places: List<Place?>, val tripId: Long?, val variantId: String?)

/** Garde le trajet affiché d'une ouverture de l'application à l'autre. */
interface CurrentTripStore {
    suspend fun load(): CurrentTrip?
    suspend fun save(trip: CurrentTrip)
}

class DataStoreCurrentTrip @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
) : CurrentTripStore {
    @Serializable
    private data class SavedPlace(val title: String, val detail: String, val lat: Double, val lon: Double, val stay: String? = null)

    @Serializable
    private data class SavedTrip(val places: List<SavedPlace?>, val tripId: Long? = null, val variantId: String? = null)

    /** Un contenu illisible est ignoré : on repart d'un trajet vide. */
    override suspend fun load(): CurrentTrip? = try {
        dataStore.data.first()[KEY]?.let { text ->
            val saved = json.decodeFromString<SavedTrip>(text)
            CurrentTrip(saved.places.map { p -> p?.let { Place(it.title, it.detail, LatLon(it.lat, it.lon), Stay.entries.find { s -> s.name == it.stay }) } }, saved.tripId, saved.variantId)
        }
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: IOException) {
        null
    }

    override suspend fun save(trip: CurrentTrip) {
        val places = trip.places.map { p -> p?.let { SavedPlace(it.title, it.detail, it.position.lat, it.position.lon, it.stay?.name) } }
        val text = json.encodeToString(SavedTrip(places, trip.tripId, trip.variantId))
        try {
            dataStore.edit { it[KEY] = text }
        } catch (_: IOException) {
            // Disque plein ou en erreur : le trajet reste affiché, il ne sera pas retrouvé au redémarrage.
        }
    }

    private companion object {
        val KEY = stringPreferencesKey("current_trip")
    }
}
