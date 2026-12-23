package fr.bifurk.data.trips

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import fr.bifurk.data.net.NetworkModule
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CurrentTripStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `trajet relu avec ses points vides, contenu illisible ignoré`() = runTest {
        val data = PreferenceDataStoreFactory.create(scope = backgroundScope) { File(folder.root, "t.preferences_pb") }
        val store = DataStoreCurrentTrip(data, NetworkModule.provideJson())
        assertNull(store.load())
        val trip = CurrentTrip(listOf(Place("Gare \"de\" Lyon", "Paris", LatLon(48.8443, 2.3733)), null), 7, "SAFE")
        store.save(trip)
        assertEquals(trip, store.load())
        data.edit { it[stringPreferencesKey("current_trip")] = "{oups" }
        assertNull(store.load())
    }
}
