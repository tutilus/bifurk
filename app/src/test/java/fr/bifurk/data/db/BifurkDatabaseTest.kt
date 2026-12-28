package fr.bifurk.data.db

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import fr.bifurk.data.routing.RoomRouteCache
import fr.bifurk.data.trips.RoomJourneyStore
import fr.bifurk.data.trips.RoomTripStore
import fr.bifurk.data.trips.TripStore
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.Stay
import fr.bifurk.model.StopKind
import fr.bifurk.model.TrackPoint
import fr.bifurk.model.Trip
import fr.bifurk.model.TripSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

// Application ordinaire : celle de Bifurk charge MapLibre, dont le code natif n'existe pas ici.
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class BifurkDatabaseTest {
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), BifurkDatabase::class.java).build()
    private val store = RoomTripStore(db.trips())
    private val journeys = RoomJourneyStore(db.journeys(), store)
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
    fun `un tracé importé suit son trajet`() = runTest {
        val track = RoutedTrack(listOf(TrackPoint(48.1, 2.1, 35.0), TrackPoint(48.2, 2.1, null)), emptyList(), 11_100)
        val id = store.create("Loire", places.take(2), "VAE", null, track)
        assertTrue(store.trips.first().single().imported)
        assertEquals(track, store.track(id))
        store.replace(id, places.take(2), "VAE", null, track.copy(lengthM = 5))
        assertEquals(5, store.track(id)!!.lengthM)
        store.replace(id, places, "VAE", null)
        assertNull(store.track(id))
        assertEquals(false, store.trips.first().single().imported)
        store.delete(store.create("B", places, "VAE", null, track))
        val left = withContext(Dispatchers.IO) { db.query("SELECT COUNT(*) FROM trip_track", null).use { it.moveToFirst(); it.getInt(0) } }
        assertEquals(0, left)
    }

    private suspend fun journeyTrips() = journeys.journeys.first().associate { j -> j.name to j.trips.map { it.name } }

    @Test
    fun `un trajet n'est que dans un voyage, à la place choisie`() = runTest {
        val (a, b, c) = listOf("A", "B", "C").map { store.create(it, places, "VAE", null) }
        val loire = journeys.create("Loire")
        val alps = journeys.create("Alpes")
        listOf(a, b, c).forEach { journeys.assign(it, loire) }
        journeys.move(c, -1)
        journeys.move(a, -1)
        journeys.assign(a, loire)
        assertEquals(listOf("A", "C", "B"), journeyTrips()["Loire"])
        journeys.move(a, 5)
        assertEquals(listOf("C", "B", "A"), journeyTrips()["Loire"])
        journeys.assign(b, alps)
        store.delete(c)
        store.replace(b, places.take(2), "VILLE", null)
        assertEquals(mapOf("Alpes" to listOf("B"), "Loire" to listOf("A")), journeyTrips())
        journeys.assign(a, null)
        journeys.move(a, 1)
        assertNull(store.trips.first().single { it.id == a }.journeyId)
    }

    @Test
    fun `les remarques restent quand les points changent`() = runTest {
        val id = store.create("A", places, "VAE", null)
        val loire = journeys.create("Loire")
        journeys.assign(id, loire)
        store.setNote(id, "Eau rare")
        journeys.setNote(loire, "En mai")
        store.replace(id, places.take(2), "VILLE", null)
        val found = journeys.journeys.first().single()
        assertEquals("En mai" to "Eau rare", found.note to found.trips.single().note)
    }

    @Test
    fun `remplacer les étapes garde celles qui restent, crée et supprime les autres`() = runTest {
        fun stage(id: Long, name: String) = Trip(id, name, places.take(2), "VAE", TripSummary("SAFE", 1, 2, 3), arrival = StopKind.AUTO)
        val loire = journeys.create("Loire", listOf(stage(0, "A"), stage(0, "B")), 45)
        val before = journeys.journeys.first().single()
        assertEquals(45 to listOf("A", "B"), before.kmPerDay to before.trips.map { it.name })
        assertEquals(StopKind.AUTO, before.trips.first().arrival)
        val uids = db.trips().all().first().associate { it.trip.id to it.trip.uid }
        val (a, b) = before.trips
        journeys.replaceStages(loire, listOf(b.copy(name = "B2", places = places, note = "n"), stage(0, "C")))
        val after = journeys.journeys.first().single()
        assertEquals(listOf("B2", "C"), after.trips.map { it.name })
        assertEquals(places, after.trips[0].places)
        assertEquals("distance inchangée", 45, after.kmPerDay)
        assertEquals(uids[b.id], db.trips().all().first().single { it.trip.id == b.id }.trip.uid)
        assertTrue(store.trips.first().none { it.id == a.id })
        journeys.replaceStages(loire, before.trips)
        assertEquals("annuler recrée l'étape supprimée", before.trips.map { it.copy(updatedAt = 0) }, journeys.journeys.first().single().trips.map { it.copy(updatedAt = 0) })
        journeys.setArrival(a.id, StopKind.FIXED)
        assertEquals(StopKind.FIXED, journeys.journeys.first().single().trips.first().arrival)
    }

    @Test
    fun `historique limité, sans doublon, à part des trajets conservés`() = runTest {
        fun trip(i: Int) = Trip(0, "T$i", listOf(places[0], places[1].copy(position = LatLon(48.0, 2.0 + i / 100.0), stay = Stay.BIVOUAC)), "VAE", null)
        val kept = store.create("Gardé", places, "VAE", null)
        val first = store.record(trip(0))
        assertEquals("le même trajet", first, store.record(trip(0)))
        assertEquals("déjà conservé", kept, store.record(Trip(0, "x", places, "VAE", null)))
        assertEquals(Stay.BIVOUAC, store.trips.first().single { it.id == first }.places[1].stay)
        val loire = journeys.create("Loire")
        val staged = store.record(trip(1))
        journeys.assign(staged, loire)
        (2..TripStore.HISTORY + 5).forEach { store.record(trip(it)) }
        val all = store.trips.first()
        assertEquals(TripStore.HISTORY, all.count { !it.pinned })
        assertTrue(all.none { it.id == first })
        assertTrue("une étape de voyage reste", all.single { it.id == staged }.pinned)
        store.clearHistory()
        assertEquals(setOf(kept, staged), store.trips.first().map { it.id }.toSet())
    }

    @Test
    fun `supprimer un voyage garde ou non ses trajets`() = runTest {
        val (a, b, c) = listOf("A", "B", "C").map { store.create(it, places, "VAE", null) }
        val kept = journeys.create("Gardé")
        val gone = journeys.create("Effacé")
        journeys.assign(a, kept)
        journeys.assign(b, gone)
        journeys.rename(kept, "Loire")
        journeys.setArchived(kept, true)
        assertEquals("Loire" to true, journeys.journeys.first().single { it.id == kept }.let { it.name to it.archived })
        journeys.delete(kept, withTrips = false)
        assertEquals(setOf(a, b, c), store.trips.first().map { it.id }.toSet())
        assertNull(store.trips.first().single { it.id == a }.journeyId)
        journeys.delete(gone, withTrips = true)
        assertEquals(setOf(a, c), store.trips.first().map { it.id }.toSet())
        assertTrue(journeys.journeys.first().isEmpty())
    }

    @Test
    fun `la version 1 de la base garde ses trajets`() = runTest {
        val app = RuntimeEnvironment.getApplication()
        val schema = Json.parseToJsonElement(File("schemas/fr.bifurk.data.db.BifurkDatabase/1.json").readText()).jsonObject["database"]!!.jsonObject
        val file = app.getDatabasePath("v1.db").also { it.parentFile!!.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            schema["entities"]!!.jsonArray.map { it.jsonObject }.forEach { e ->
                old.execSQL(e["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", e["tableName"]!!.jsonPrimitive.content))
            }
            schema["setupQueries"]!!.jsonArray.forEach { old.execSQL(it.jsonPrimitive.content) }
            for (id in 1..2) {
                old.execSQL("INSERT INTO trip VALUES ($id, 'Trajet $id', 'VAE', 10, 2$id, 'SAFE', 8300, 1560, NULL)")
                old.execSQL("INSERT INTO waypoint VALUES ($id, 0, 'Gare', '', 48.0, 2.0), ($id, 1, 'Quai', '', 49.0, 2.0)")
            }
            old.version = 1
        }
        // Room compare le schéma obtenu à celui attendu, et refuse d'ouvrir la base s'il diffère.
        val migrated = Room.databaseBuilder(app, BifurkDatabase::class.java, "v1.db").addMigrations(*MIGRATIONS).build()
        try {
            val trips = RoomTripStore(migrated.trips())
            val found = trips.trips.first()
            assertEquals(listOf("Trajet 2", "Trajet 1"), found.map { it.name })
            assertEquals(listOf("Gare", "Quai"), found.first().places.map { it.title })
            assertEquals(TripSummary("SAFE", 8300, 1560, null), found.first().summary)
            val uids = migrated.trips().all().first().map { it.trip.uid }
            assertEquals(2, uids.toSet().size)
            assertTrue("déjà enregistrés, donc conservés", found.all { it.pinned })
            uids.forEach { assertEquals(it, UUID.fromString(it).toString()) }
            val moved = RoomJourneyStore(migrated.journeys(), trips)
            moved.assign(1, moved.create("Loire"))
            assertEquals(listOf("Trajet 1"), moved.journeys.first().single().trips.map { it.name })
            assertEquals("", moved.journeys.first().single().let { it.note + it.trips.single().note })
        } finally {
            migrated.close()
        }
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
