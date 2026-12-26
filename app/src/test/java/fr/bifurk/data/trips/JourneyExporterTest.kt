package fr.bifurk.data.trips

import fr.bifurk.analysis.RouteAnalyzer
import fr.bifurk.analysis.SegmentClassifier
import fr.bifurk.data.net.NetworkModule
import fr.bifurk.data.poi.PoiStore
import fr.bifurk.data.routing.ProfileCatalog
import fr.bifurk.data.routing.RoutingEngine
import fr.bifurk.data.routing.RoutingException
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.data.settings.NetworkConsents
import fr.bifurk.data.settings.PoiPreferences
import fr.bifurk.data.settings.PoiPreferencesStore
import fr.bifurk.model.Journey
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.Poi
import fr.bifurk.model.PoiCategory
import fr.bifurk.model.RoutePoi
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.TrackPoint
import fr.bifurk.model.Trip
import fr.bifurk.model.TripSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

class JourneyExporterTest {
    private val json = NetworkModule.provideJson()
    private val ends = listOf(Place("A", "", LatLon(48.0, 2.0)), Place("Étape", "", LatLon(48.05, 2.0)), Place("B", "", LatLon(48.1, 2.0)))
    private val track = RoutedTrack(ends.map { TrackPoint(it.position.lat, it.position.lon, 35.0) }, emptyList(), 11_000)
    private val requests = mutableListOf<RouteRequest>()
    private var failure: RoutingException? = null
    private val summaries = mutableMapOf<Long, TripSummary>()
    private var routing = true

    private val trips = object : TripStore {
        override val trips = flowOf(emptyList<Trip>())
        override suspend fun create(name: String, places: List<Place>, bikeId: String, summary: TripSummary?, track: RoutedTrack?) = 0L
        override suspend fun replace(id: Long, places: List<Place>, bikeId: String, summary: TripSummary?, track: RoutedTrack?) = Unit
        override suspend fun track(id: Long) = this@JourneyExporterTest.track.takeIf { id == 3L }
        override suspend fun setSummary(id: Long, summary: TripSummary) {
            summaries[id] = summary
        }
        override suspend fun rename(id: Long, name: String) = Unit
        override suspend fun delete(id: Long) = Unit
    }
    private val cafe = PoiCategory("cafe", "Cafés", "Café")
    private val pois = object : PoiStore {
        override val categories = listOf(cafe, PoiCategory("water", "Eau", "Eau"))
        override suspend fun age() = 0L
        override suspend fun download() = Unit
        override suspend fun around(track: List<TrackPoint>, radiusM: Int, categories: Set<PoiCategory>) =
            categories.map { RoutePoi(Poi(it, LatLon(48.05, 2.0), "Chez ${it.id} $radiusM"), 1.0, 1.0) }
        override suspend fun passes(track: List<TrackPoint>, radiusM: Int, category: PoiCategory) = emptyList<Double>()
        override suspend fun hasNear(position: LatLon, radiusM: Int, category: PoiCategory) = null
    }

    private fun exporter() = JourneyExporter(
        trips,
        object : RoutingEngine {
            override suspend fun route(request: RouteRequest): RoutedTrack {
                requests += request
                failure?.let { throw it }
                return track
            }
        },
        ProfileCatalog.parse(json, File("../profiles/catalog.json").readText(), File("../profiles/bikes.json").readText()),
        RouteAnalyzer(SegmentClassifier.parse(json, File("src/main/assets/segment-classification.json").readText())),
        object : ConsentStore {
            override val consents get() = flowOf(NetworkConsents(routing = routing, answered = true))
            override suspend fun saveConsents(consents: NetworkConsents) = Unit
        },
        pois,
        object : PoiPreferencesStore {
            override val poiPreferences = MutableStateFlow(PoiPreferences(hidden = setOf("water"), radiusM = 300))
            override suspend fun updatePoiPreferences(change: (PoiPreferences) -> PoiPreferences) = Unit
        },
    )

    private val journey = Journey(
        1,
        "Loire à vélo",
        false,
        listOf(
            Trip(1, "Tonnerre – Cravant", ends, "CLASSIC", TripSummary("SHORT", 1, 1, 1)),
            Trip(2, "Jour 2", ends, "EBIKE", null),
            Trip(3, "Import", ends, "CLASSIC", null, imported = true),
        ),
    )

    @Test
    fun `un fichier numéroté par trajet, avec sa variante et son vélo`() = runTest {
        val progress = mutableListOf<Int>()
        val files = exporter().export(journey, withPois = false, onProgress = progress::add)
        assertEquals(listOf("Loire à vélo 01 – Tonnerre – Cravant.gpx", "Loire à vélo 02 – Jour 2.gpx", "Loire à vélo 03 – Import.gpx"), files.map { it.name })
        assertEquals(listOf(1, 2, 3), progress)
        assertEquals("le tracé importé ne se calcule pas", listOf("short", "safe"), requests.map { it.profile })
        assertEquals("10", requests[1].overrides["uphillcost"])
        assertEquals("le trajet jamais calculé reçoit ses chiffres", mapOf(2L to "SAFE"), summaries.mapValues { it.value.variantId })
        assertTrue(files.all { "<trkpt" in it.content && "Chez" !in it.content })
    }

    @Test
    fun `les points d'intérêt suivent les réglages`() = runTest {
        val content = exporter().export(journey, withPois = true).first().content
        assertTrue("Chez cafe 300" in content && "Chez water" !in content)
    }

    @Test
    fun `un trajet impossible arrête tout et se nomme`() = runTest {
        suspend fun message(): String = try {
            exporter().export(journey, withPois = false)
            fail("échec attendu")
            ""
        } catch (e: JourneyExportException) {
            e.message!!
        }
        failure = RoutingException.Unauthorized()
        assertTrue(message().startsWith("« Tonnerre – Cravant » : Le serveur refuse"))
        routing = false
        requests.clear()
        assertTrue("désactivé" in message())
        assertTrue("rien n'est envoyé sans accord", requests.isEmpty())
        val imported = journey.copy(trips = journey.trips.takeLast(1))
        assertEquals("un voyage importé s'exporte sans réseau", 1, exporter().export(imported, withPois = false).size)
    }
}
