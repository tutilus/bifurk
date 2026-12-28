package fr.bifurk.ui.planning

import fr.bifurk.analysis.RouteAnalyzer
import fr.bifurk.analysis.SegmentClassifier
import fr.bifurk.data.geocoding.Geocoder
import fr.bifurk.data.net.NetworkModule
import fr.bifurk.data.routing.ProfileCatalog
import fr.bifurk.data.routing.RoutingEngine
import fr.bifurk.data.routing.RoutingException
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.data.settings.NetworkConsents
import fr.bifurk.data.trips.JourneyStore
import fr.bifurk.data.trips.StopNamer
import fr.bifurk.data.trips.TripRouter
import fr.bifurk.data.trips.TripStore
import fr.bifurk.model.Journey
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.Stay
import fr.bifurk.model.StopKind
import fr.bifurk.model.TrackPoint
import fr.bifurk.model.Trip
import fr.bifurk.model.TripSummary
import fr.bifurk.ui.map.MarkerKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalCoroutinesApi::class)
class JourneyMapViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private fun place(name: String, lat: Double) = Place(name, "", LatLon(lat, 2.0))
    private fun trip(id: Long, from: Double, to: Double, imported: Boolean = false) =
        Trip(id, "Étape $id", listOf(place("a$id", from), place("b$id", to)), "CLASSIC", TripSummary("SHORT", 1, 1, 1), 1, id.toInt(), imported)

    private val stored = MutableStateFlow(listOf(trip(1, 48.0, 48.3), trip(2, 48.3, 48.6), trip(3, 48.8, 49.0)))
    private var failure: RoutingException? = null
    private val requests = mutableListOf<RouteRequest>()

    private val trips = object : TripStore {
        override val trips = stored
        override suspend fun create(name: String, places: List<Place>, bikeId: String, summary: TripSummary?, track: RoutedTrack?) = 0L
        override suspend fun replace(id: Long, places: List<Place>, bikeId: String, summary: TripSummary?, track: RoutedTrack?) {
            stored.value = stored.value.map { if (it.id == id) it.copy(places = places, bikeId = bikeId, summary = summary) else it }
        }
        override suspend fun track(id: Long) = stored.value.first { it.id == id }.places.map { it.position }.toTrack()
        override suspend fun setSummary(id: Long, summary: TripSummary) = Unit
        override suspend fun rename(id: Long, name: String) = Unit
        override suspend fun setNote(id: Long, note: String) = Unit
        override suspend fun delete(id: Long) = Unit
        override suspend fun record(trip: Trip, track: RoutedTrack?) = 0L
        override suspend fun setPinned(id: Long, pinned: Boolean) = Unit
        override suspend fun clearHistory() = Unit
    }
    private val journeys = object : JourneyStore {
        override val journeys = stored.map { listOf(Journey(1, "Loire", false, it)) }
        override suspend fun create(name: String) = 0L
        override suspend fun create(name: String, stages: List<Trip>, kmPerDay: Int?) = 0L
        override suspend fun replaceStages(id: Long, stages: List<Trip>, kmPerDay: Int?) = Unit.also {
            stored.value = stages.mapIndexed { i, t -> if (t.id == 0L) t.copy(id = 100L + i) else t }
        }
        override suspend fun replaceStage(stage: Trip) = Unit
        override suspend fun setArrival(tripId: Long, arrival: StopKind) = Unit.also {
            stored.value = stored.value.map { if (it.id == tripId) it.copy(arrival = arrival) else it }
        }
        override suspend fun rename(id: Long, name: String) = Unit
        override suspend fun setNote(id: Long, note: String) = Unit
        override suspend fun setArchived(id: Long, archived: Boolean) = Unit
        override suspend fun delete(id: Long, withTrips: Boolean) = Unit
        override suspend fun assign(tripId: Long, journeyId: Long?) = Unit
        override suspend fun move(tripId: Long, offset: Int) = Unit
    }
    private val json = NetworkModule.provideJson()

    private fun List<LatLon>.toTrack() = RoutedTrack(map { TrackPoint(it.lat, it.lon, null) }, emptyList(), 1234)

    private var names = false
    private val towns = mutableListOf<LatLon>()
    private val consents = object : ConsentStore {
        override val consents get() = flowOf(NetworkConsents(routing = true, answered = true, stopNames = names))
        override suspend fun saveConsents(consents: NetworkConsents) = Unit
    }
    private val geocoder = object : Geocoder {
        override suspend fun search(query: String, near: LatLon?, limit: Int) = emptyList<Place>()
        override suspend fun town(position: LatLon): String {
            towns += position
            return "Dornecy"
        }
    }

    private fun viewModel() = JourneyMapViewModel(
        journeys,
        TripRouter(
            trips,
            object : RoutingEngine {
                override suspend fun route(request: RouteRequest): RoutedTrack {
                    requests += request
                    failure?.let { throw it }
                    return request.waypoints.toTrack()
                }
            },
            ProfileCatalog.parse(json, File("../profiles/catalog.json").readText(), File("../profiles/bikes.json").readText()),
            RouteAnalyzer(SegmentClassifier.parse(json, File("src/main/assets/segment-classification.json").readText())),
            consents,
        ),
        StopNamer(geocoder, consents),
    )

    private fun ends() = stored.value.map { t -> t.places.first().position.lat to t.places.last().position.lat }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `déplacer un arrêt change les deux étapes, que l'on peut remettre`() = scope.runTest {
        val vm = viewModel()
        vm.open(1)
        advanceUntilIdle()
        val before = stored.value
        requests.clear()
        vm.moveStop(1, LatLon(48.4, 2.0))
        assertEquals("le marqueur reste où il est déposé", 48.4, vm.state.value.markers.single { it.id == 1L }.position.lat, 0.0)
        advanceUntilIdle()
        assertEquals(listOf(48.0 to 48.4, 48.4 to 48.6, 48.8 to 49.0), ends())
        assertEquals("la variante choisie est gardée", listOf("SHORT", "SHORT"), stored.value.take(2).map { it.summary!!.variantId })
        assertTrue("les chiffres sont refaits", stored.value[0].summary!!.distanceM == 1234)
        assertEquals(48.4, vm.state.value.paths[2]!!.positions.first().lat, 0.0)
        assertTrue("seules ces étapes sont demandées", requests.all { it.waypoints.any { p -> p.lat == 48.4 } })
        assertNull(vm.state.value.moving)
        vm.undo()
        advanceUntilIdle()
        assertEquals(before, stored.value)
        assertEquals(48.3, vm.state.value.paths[2]!!.positions.first().lat, 0.0)
    }

    @Test
    fun `un arrêt suivi d'un trou ne change que l'étape qui y arrive`() = scope.runTest {
        val vm = viewModel()
        vm.open(1)
        advanceUntilIdle()
        vm.moveStop(2, LatLon(48.7, 2.0))
        advanceUntilIdle()
        vm.moveStop(0, LatLon(47.9, 2.0))
        advanceUntilIdle()
        vm.moveStop(3, LatLon(49.1, 2.0))
        advanceUntilIdle()
        assertEquals(listOf(47.9 to 48.3, 48.3 to 48.7, 48.8 to 49.1), ends())
    }

    @Test
    fun `un calcul impossible laisse les étapes en place et le dit`() = scope.runTest {
        val vm = viewModel()
        vm.open(1)
        advanceUntilIdle()
        val before = stored.value
        val revision = vm.state.value.revision
        failure = RoutingException.Unauthorized()
        vm.moveStop(1, LatLon(48.4, 2.0))
        advanceUntilIdle()
        assertEquals(before, stored.value)
        assertNotNull(vm.state.value.message)
        assertEquals(48.3, vm.state.value.markers.single { it.id == 1L }.position.lat, 0.0)
        assertTrue("la carte remet le marqueur", vm.state.value.revision > revision)
    }

    @Test
    fun `un tracé importé ne se déplace pas`() = scope.runTest {
        stored.value = listOf(trip(1, 48.0, 48.3), trip(2, 48.3, 48.6, imported = true))
        val vm = viewModel()
        vm.open(1)
        advanceUntilIdle()
        val stops = vm.state.value.markers.filter { it.kind != MarkerKind.STAGE }
        assertEquals(listOf(true, false, false), stops.map { it.movable })
        val before = stored.value
        vm.moveStop(1, LatLon(48.4, 2.0))
        advanceUntilIdle()
        assertEquals(before, stored.value)
    }

    /** Voyage de deux étapes : 0 à 100 km avec un passage au km 60, puis jusqu'au km 200. */
    private fun twoStages(): JourneyMapViewModel {
        fun km(name: String, km: Double) = place(name, 48 + km / 111.195)
        val dense = listOf(km("A", 0.0), km("Pont", 60.0), km("Camping", 100.0))
        stored.value = listOf(
            Trip(1, "A – Camping", dense, "CLASSIC", TripSummary("SHORT", 1, 1, 1), 1, 0, note = "un"),
            Trip(2, "Ma belle étape", listOf(km("Camping", 100.0), km("B", 200.0)), "CLASSIC", TripSummary("SHORT", 1, 1, 1), 1, 1, note = "deux"),
        )
        return viewModel().also { it.open(1) }
    }
    private fun at(km: Double) = LatLon(48 + km / 111.195, 2.0)
    private fun stages() = stored.value.map { t -> t.places.map { it.title } }

    @Test
    fun `glisser un arrêt sur le tracé, un passage dépassé change d'étape`() = scope.runTest {
        val vm = twoStages()
        advanceUntilIdle()
        vm.moveStop(1, at(50.0), toleranceM = 300.0)
        advanceUntilIdle()
        assertEquals(listOf(listOf("A", "Arrêt au km 50"), listOf("Arrêt au km 50", "Pont", "B")), stages())
        assertEquals("un nom proposé suit, un nom choisi reste", listOf("A – Arrêt au km 50", "Ma belle étape"), stored.value.map { it.name })
        assertEquals(StopKind.FIXED, stored.value[0].arrival)
        vm.moveStop(1, at(150.0), toleranceM = 300.0)
        advanceUntilIdle()
        assertEquals(listOf(listOf("A", "Pont", "Arrêt au km 150"), listOf("Arrêt au km 150", "B")), stages())
    }

    @Test
    fun `couper puis réunir`() = scope.runTest {
        val vm = twoStages()
        advanceUntilIdle()
        assertEquals(0 to 80, vm.locate(at(80.0))!!.let { it.first to (it.second / 1000).roundToInt() })
        vm.cut(at(80.0))
        advanceUntilIdle()
        assertEquals(listOf(listOf("A", "Pont", "Arrêt au km 80"), listOf("Arrêt au km 80", "Camping"), listOf("Camping", "B")), stages())
        assertEquals("la variante reste", listOf("SHORT", "SHORT", "SHORT"), stored.value.map { it.summary!!.variantId })
        vm.removeStop(1)
        advanceUntilIdle()
        assertEquals(listOf(listOf("A", "Pont", "Camping"), listOf("Camping", "B")), stages())
        vm.setFixed(1, false)
        advanceUntilIdle()
        assertEquals(StopKind.VIA, stored.value[0].arrival)
        vm.removeStop(1)
        advanceUntilIdle()
        assertEquals("un lieu de passage reste sur le parcours", listOf(listOf("A", "Pont", "Camping", "B")), stages())
        assertEquals("un\ndeux", stored.value.single().note)
        vm.undo()
        advanceUntilIdle()
        assertEquals(2, stored.value.size)
        val before = stored.value
        vm.cut(at(100.2))
        advanceUntilIdle()
        assertEquals("trop près d'un arrêt", before, stored.value)
        assertNotNull(vm.state.value.message)
    }

    @Test
    fun `bouger le départ d'une balade bouge aussi son arrivée`() = scope.runTest {
        val (home, far) = place("Maison", 48.0) to place("Loin", 48.5)
        fun trip(id: Long, vararg p: Place) = Trip(id, "J$id", p.toList(), "CLASSIC", TripSummary("SHORT", 1, 1, 1), 1, id.toInt(), arrival = StopKind.AUTO)
        for (trips in listOf(listOf(trip(1, home, far), trip(2, far, home)), listOf(trip(1, home, far, home)))) {
            stored.value = trips
            val vm = viewModel()
            vm.open(1)
            advanceUntilIdle()
            assertEquals(1, vm.state.value.markers.count { it.position == home.position })
            vm.moveStop(0, LatLon(47.9, 2.0))
            advanceUntilIdle()
            assertEquals(listOf(47.9, 47.9), listOf(stored.value.first().places.first(), stored.value.last().places.last()).map { it.position.lat })
            assertEquals("l'arrêt du milieu n'est pas fixé pour autant", StopKind.AUTO, stored.value.first().arrival)
        }
    }

    @Test
    fun `lieu où dormir, puis nom choisi`() = scope.runTest {
        val vm = twoStages()
        advanceUntilIdle()
        val hotel = Place("12 Rue du Pont", "89000 Auxerre", LatLon(at(105.0).lat, 2.05), Stay.LODGING)
        vm.setStop(1, hotel)
        advanceUntilIdle()
        assertEquals(listOf(hotel, hotel), listOf(stored.value[0].places.last(), stored.value[1].places.first()))
        assertEquals(StopKind.FIXED, stored.value[0].arrival)
        vm.renameStop(1, " Chez Paul ")
        advanceUntilIdle()
        assertEquals(listOf("A – Chez Paul", "Ma belle étape"), stored.value.map { it.name })
        assertEquals(hotel.copy(title = "Chez Paul"), stored.value[1].places.first())
    }

    @Test
    fun `les arrêts prennent le nom de leur commune, avec accord seulement`() = scope.runTest {
        val vm = twoStages()
        advanceUntilIdle()
        vm.cut(at(80.0))
        advanceUntilIdle()
        assertEquals("Arrêt au km 80", stored.value[0].places.last().title)
        assertTrue("rien n'est envoyé sans accord", towns.isEmpty())
        names = true
        vm.nameStops()
        advanceUntilIdle()
        assertEquals(listOf("A – Dornecy", "Dornecy – Camping"), stored.value.take(2).map { it.name })
        assertEquals("un lieu choisi n'est pas envoyé", 1, towns.size)
        assertEquals("Arrêt au km 80", stored.value[1].places.first().detail)
    }

    @Test
    fun `tirer le tracé fait passer l'étape ailleurs`() = scope.runTest {
        val vm = twoStages()
        advanceUntilIdle()
        vm.pull(at(30.0), LatLon(at(30.0).lat, 2.2))
        advanceUntilIdle()
        assertEquals(listOf("A", "Pont", "Camping"), stages()[0].filterNot { it.startsWith("Point") })
        assertEquals("avant le pont", 2.2, stored.value[0].places[1].position.lon, 0.0)
    }

    @Test
    fun `un nouvel ordre ne redemande aucun tracé, une étape ajoutée si`() = scope.runTest {
        val vm = viewModel()
        vm.open(1)
        advanceUntilIdle()
        requests.clear()
        vm.toggle(3)
        stored.value = stored.value.reversed()
        advanceUntilIdle()
        assertEquals(listOf(3L, 2L, 1L), vm.state.value.trips.map { it.id })
        assertTrue(requests.isEmpty())
        stored.value = stored.value.drop(1) + trip(4, 48.0, 47.0)
        advanceUntilIdle()
        assertEquals(1, requests.size)
        assertEquals(setOf(1L, 2L, 4L), vm.state.value.paths.keys)
        assertNull("l'étape retirée n'est plus choisie", vm.state.value.selected)
    }
}
