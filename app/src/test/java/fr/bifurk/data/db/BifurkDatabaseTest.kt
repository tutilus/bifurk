package fr.bifurk.data.db

import android.app.Application
import androidx.room.Room
import fr.bifurk.data.routing.RoomRouteCache
import fr.bifurk.data.trips.RoomTripStore
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.TrackPoint
import fr.bifurk.model.TripSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// Application ordinaire : celle de Bifurk charge MapLibre, dont le code natif n'existe pas ici.
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class BifurkDatabaseTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), BifurkDatabase::class.java).build()
    private val store = RoomTripStore(db.trips())
    private val places = listOf("Gare", "Pont", "Parc", "Quai").mapIndexed { i, t -> Place(t, "détail", LatLon(48.0 + i, 2.0)) }

    @After
    fun close() = db.close()

    @Test
    fun `un trajet garde l'ordre de ses points, son vélo et ses chiffres`() = runTest {
        val summary = TripSummary("SAFE", 8300, 1560, null)
        val id = store.create("Travail", places, "VAE", summary)
        val trip = store.trips.first().single()
        assertEquals(id, trip.id)
        assertEquals("Travail", trip.name)
        assertEquals(places, trip.places)
        assertEquals("VAE", trip.bikeId)
        assertEquals(summary, trip.summary)
    }

    @Test
    fun `remplacer, compléter, renommer`() = runTest {
        val id = store.create("Travail", places, "VAE", TripSummary("SAFE", 1, 2, 3))
        store.replace(id, places.reversed().take(2), "VILLE", null)
        store.rename(id, "Retour")
        val trip = store.trips.first().single()
        assertEquals(places.reversed().take(2), trip.places)
        assertEquals("VILLE" to "Retour", trip.bikeId to trip.name)
        assertNull(trip.summary)
        store.setSummary(id, TripSummary("SHORT", 4, 5, 6))
        assertEquals(TripSummary("SHORT", 4, 5, 6), store.trips.first().single().summary)
    }

    @Test
    fun `supprimer un trajet retire ses points, le remplacer ensuite est sans effet`() = runTest {
        val id = store.create("A", places, "VAE", null)
        val other = store.create("B", places, "VAE", null)
        store.delete(id)
        store.replace(id, places, "VAE", null)
        assertEquals(listOf(other), store.trips.first().map { it.id })
        val left = withContext(Dispatchers.IO) {
            db.query("SELECT COUNT(*) FROM waypoint", null).use { it.moveToFirst(); it.getInt(0) }
        }
        assertEquals(places.size, left)
    }

    @Test
    fun `cache de tracés, limité aux derniers utilisés`() = runTest {
        val dao = db.cachedRoutes()
        val cache = RoomRouteCache(dao)
        val track = RoutedTrack(listOf(TrackPoint(48.1, 2.1, 35.0)), emptyList(), 12)
        assertNull(cache.get("a"))
        cache.put("a", track, now = 1_000)
        assertEquals(track, cache.get("a")!!.track)
        assertEquals(1_000, cache.get("a")!!.computedAt)
        // « a » vient d'être relu : c'est « b », plus ancien, qui part.
        dao.put(CachedRouteEntity("b", ByteArray(0), 2_000, 2_000), max = 10)
        dao.put(CachedRouteEntity("c", ByteArray(0), 3_000, 3_000), max = 2)
        assertEquals(listOf(true, false, true), listOf("a", "b", "c").map { dao.find(it) != null })
        assertNull("contenu illisible ignoré", cache.get("c"))
        assertTrue(dao.find("a")!!.usedAt > 1_000)
    }
}
