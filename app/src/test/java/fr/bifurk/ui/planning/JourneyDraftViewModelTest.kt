package fr.bifurk.ui.planning

import fr.bifurk.analysis.RouteAnalyzer
import fr.bifurk.analysis.SegmentClassifier
import fr.bifurk.data.geocoding.Geocoder
import fr.bifurk.data.location.LocationSource
import fr.bifurk.data.net.NetworkModule
import fr.bifurk.data.routing.LoopFinder
import fr.bifurk.data.routing.ProfileCatalog
import fr.bifurk.data.routing.RoutingEngine
import fr.bifurk.data.routing.RoutingException
import fr.bifurk.data.settings.BikeStore
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.data.settings.NetworkConsents
import fr.bifurk.data.trips.JourneyStore
import fr.bifurk.data.trips.StopNamer
import fr.bifurk.model.Journey
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.Stay
import fr.bifurk.model.StopKind
import fr.bifurk.model.TrackPoint
import fr.bifurk.model.Trip
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class JourneyDraftViewModelTest {
    private val kmLat = 1 / 111.195
    private fun at(km: Double, lon: Double = 2.0) = LatLon(45 + km * kmLat, lon)
    private val a = Place("A", "", at(0.0))
    private val b = Place("B", "", at(120.0))
    private val requests = mutableListOf<RouteRequest>()
    private var failure: RoutingException? = null
    private val consents = MutableStateFlow(NetworkConsents(routing = true, answered = true))
    private val json = NetworkModule.provideJson()

    /** Lignes droites, un point tous les kilomètres environ. */
    private val engine = object : RoutingEngine {
        override suspend fun route(request: RouteRequest): RoutedTrack {
            requests += request
            failure?.let { throw it }
            val points = request.waypoints.zipWithNext().flatMap { (p, q) -> (0..60).map { LatLon(p.lat + (q.lat - p.lat) * it / 60, p.lon + (q.lon - p.lon) * it / 60) } }
            return RoutedTrack(points.map { TrackPoint(it.lat, it.lon, 100.0) }, emptyList(), 120_000)
        }
    }
    private val store = object : JourneyStore {
        override val journeys = MutableStateFlow<List<Journey>>(emptyList())
        override suspend fun create(name: String) = error("inutile")
        override suspend fun create(name: String, stages: List<Trip>, kmPerDay: Int?): Long {
            journeys.value = listOf(Journey(7, name, false, stages.mapIndexed { i, t -> t.copy(id = i + 1L) }, kmPerDay = kmPerDay))
            return 7
        }
        override suspend fun replaceStages(id: Long, stages: List<Trip>, kmPerDay: Int?) {
            journeys.value = journeys.value.map { it.copy(trips = stages, kmPerDay = kmPerDay ?: it.kmPerDay) }
        }
        override suspend fun replaceStage(stage: Trip) = Unit
        override suspend fun setArrival(tripId: Long, arrival: StopKind) = Unit
        override suspend fun rename(id: Long, name: String) = Unit
        override suspend fun setNote(id: Long, note: String) = Unit
        override suspend fun setArchived(id: Long, archived: Boolean) = Unit
        override suspend fun delete(id: Long, withTrips: Boolean) = Unit
        override suspend fun assign(tripId: Long, journeyId: Long?) = Unit
        override suspend fun move(tripId: Long, offset: Int) = Unit
    }

    private val geocoder = object : Geocoder {
        override suspend fun search(query: String, near: LatLon?, limit: Int) = emptyList<Place>()
        override suspend fun town(position: LatLon) = "Commune"
    }
    private val settings = object : ConsentStore {
        override val consents = this@JourneyDraftViewModelTest.consents
        override suspend fun saveConsents(consents: NetworkConsents) {
            this.consents.value = consents
        }
    }

    private fun viewModel() = JourneyDraftViewModel(
        geocoder,
        object : LocationSource {
            override suspend fun current() = at(0.0)
        },
        settings,
        engine,
        ProfileCatalog.parse(json, File("../profiles/catalog.json").readText(), File("../profiles/bikes.json").readText()),
        RouteAnalyzer(SegmentClassifier.parse(json, File("src/main/assets/segment-classification.json").readText())),
        object : BikeStore {
            override val bikeId = MutableStateFlow<String?>(null)
            override suspend fun saveBike(id: String) = Unit
        },
        store,
        StopNamer(geocoder, settings),
        LoopFinder(engine),
    ).also { opened += it }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    private val opened = mutableListOf<JourneyDraftViewModel>()

    /** Le découpage se calcule hors du fil principal : on attend qu'il s'arrête avant de retirer celui-ci. */
    @After
    fun tearDown() {
        runBlocking { opened.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    private suspend fun JourneyDraftViewModel.ready(check: (JourneyDraftState) -> Boolean = { true }) = state.first { it.canSave && check(it) }

    private suspend fun JourneyDraftViewModel.atStages(): JourneyDraftState {
        editPoint(state.value.stops.start.id); choose(a)
        editPoint(state.value.stops.end.id); choose(b)
        goTo(DraftStep.PATH)
        state.first { it.route != null && it.computing.isEmpty() }
        goTo(DraftStep.STAGES)
        return ready()
    }

    private fun JourneyDraftState.km() = stages.map { (it.plan.toM / 1000).roundToInt() }

    @Test
    fun `de A à B, découpé selon les kilomètres par jour, puis enregistré`() = runTest(timeout = 10.seconds) {
        val vm = viewModel()
        vm.goTo(DraftStep.PATH)
        assertEquals("rien sans départ ni arrivée", DraftStep.POINTS, vm.state.value.step)
        assertEquals(listOf(60, 120), vm.atStages().km())
        vm.setKmPerDay(35)
        val s = vm.ready { it.stages.size == 3 }
        assertEquals(listOf(40, 80, 120), s.km())
        assertEquals("numéros et arrêts", listOf(1, 2, 3), s.stageMarkers.map { it.number }.filter { it > 0 })
        var saved: Long? = null
        vm.save { saved = it }
        val journey = store.journeys.first { it.isNotEmpty() }.single()
        assertEquals(7L, saved)
        assertEquals("A – B" to 35, journey.name to journey.kmPerDay)
        assertEquals(listOf("A – Arrêt au km 40", "Arrêt au km 40 – Arrêt au km 80", "Arrêt au km 80 – B"), journey.trips.map { it.name })
        assertEquals("les chiffres sont ceux du parcours", 120_000, journey.totals.distanceM)
        assertEquals(0, journey.totals.missing)
    }

    @Test
    fun `sans découper, une seule étape`() = runTest(timeout = 10.seconds) {
        val vm = viewModel()
        vm.atStages()
        vm.goTo(DraftStep.PATH)
        vm.save {}
        assertEquals(listOf("A – B"), store.journeys.first { it.isNotEmpty() }.single().trips.map { it.name })
    }

    @Test
    fun `un arrêt gardé résiste au changement de distance, libéré il disparaît`() = runTest(timeout = 10.seconds) {
        val vm = viewModel()
        vm.setKmPerDay(35)
        vm.atStages()
        repeat(3) { vm.toggleNight(0) }
        assertEquals(listOf(40, 80, 120), vm.ready { it.nights.size == 1 }.km())
        vm.setKmPerDay(100)
        assertEquals(listOf(40, 120), vm.ready { it.stages.size == 2 }.km())
        vm.toggleNight(0)
        val s = vm.ready { it.stages.size == 1 }
        assertEquals("aucun point ne reste sur le chemin", 2, s.stops.items.size)
    }

    @Test
    fun `glisser un arrêt le long du tracé ou à l'écart`() = runTest(timeout = 10.seconds) {
        val vm = viewModel()
        vm.setKmPerDay(60)
        vm.atStages()
        vm.moveNight(0, at(70.0, 2.001), toleranceM = 500.0)
        var s = vm.ready { it.km().first() == 70 }
        assertEquals("sur le tracé, même un peu à côté", 2.0, s.stops.items[1].place!!.position.lon, 1e-9)
        vm.moveNight(0, at(50.0, 2.3), toleranceM = 500.0)
        s = vm.ready { it.stops.items[1].place?.position == at(50.0, 2.3) && it.nights.size == 1 && it.stages.firstOrNull()?.plan?.places?.last()?.position == at(50.0, 2.3) }
        assertEquals("l'ancien arrêt ne reste pas", 3, s.stops.items.size)
        assertEquals(3, requests.last().waypoints.size)
    }

    @Test
    fun `dormir au camping, avec les communes des autres arrêts`() = runTest(timeout = 10.seconds) {
        val vm = viewModel()
        vm.setKmPerDay(35)
        vm.atStages()
        val camp = Place("Camping du Lac", "", at(42.0, 2.02), Stay.CAMPSITE)
        vm.setNight(0, camp)
        vm.ready { it.nights.size == 1 && it.stages.first().plan.places.last() == camp }
        assertTrue(!vm.state.value.namesAllowed)
        vm.allowNames()
        val s = vm.ready { it.names.isNotEmpty() }
        assertEquals(listOf("Camping du Lac", "Commune", "B"), s.stages.map { it.plan.places.last().title })
        vm.save {}
        val trips = store.journeys.first { it.isNotEmpty() }.single().trips
        assertEquals(listOf("A – Camping du Lac", "Camping du Lac – Commune", "Commune – B"), trips.map { it.name })
        assertEquals(Stay.CAMPSITE, trips[1].places.first().stay)
        vm.start()
        assertTrue("l'accord vaut pour les voyages suivants", vm.state.value.namesAllowed)
    }

    @Test
    fun `la recherche est orientée vers les points déjà choisis`() = runTest(timeout = 10.seconds) {
        val vm = viewModel()
        val (start, end) = vm.state.value.stops.let { it.start.id to it.end.id }
        vm.editPoint(start)
        assertEquals(null, vm.search.center)
        vm.choose(a)
        vm.editPoint(end)
        assertEquals(a.position, vm.search.center)
        vm.choose(b)
        vm.editPoint(end)
        assertEquals("le point modifié d'abord", b.position, vm.search.center)
    }

    @Test
    fun `balade, une boucle choisie puis ajustée`() = runTest(timeout = 10.seconds) {
        // Le moteur d'essai annonce toujours 120 km.
        val vm = viewModel()
        vm.setLoop(true)
        vm.setLoopKm(120)
        vm.editPoint(vm.state.value.stops.start.id); vm.choose(a)
        assertTrue("un seul point suffit", vm.state.value.complete)
        vm.trace()
        val found = vm.state.first { it.loops is LoopsState.Found }
        assertEquals(DraftStep.LOOPS, found.step)
        assertEquals(3, (found.loops as LoopsState.Found).loops.size)
        vm.selectLoop(1)
        vm.useLoop()
        var s = vm.state.first { it.route != null && it.computing.isEmpty() }
        assertEquals(DraftStep.PATH, s.step)
        assertEquals("l'arrivée ne cache pas le départ", 1, s.pathMarkers.count { it.position == a.position })
        val moved = at(5.0)
        vm.movePathPoint(s.stops.start.id, moved)
        s = vm.state.first { it.computing.isEmpty() && it.route != null }
        assertEquals("le départ est aussi l'arrivée", listOf(moved, moved), s.stops.waypoints()!!.let { listOf(it.first(), it.last()) })
        vm.save {}
        val journey = store.journeys.first { it.isNotEmpty() }.single()
        assertTrue(journey.loop)
        assertTrue(journey.name.startsWith("Balade depuis Point") && journey.trips.single().name == journey.name)
        vm.leavePath()
        assertEquals("retour aux boucles", DraftStep.LOOPS, vm.state.value.step)
        assertEquals(2, vm.state.value.stops.items.size)
        vm.setLoop(false)
        assertEquals("un voyage va ailleurs", null, vm.state.value.stops.end.place)
    }

    @Test
    fun `balade par des lieux choisis, sur plusieurs jours`() = runTest(timeout = 10.seconds) {
        val vm = viewModel()
        vm.setLoop(true)
        vm.editPoint(vm.state.value.stops.start.id); vm.choose(a)
        vm.addPoint(); vm.choose(b)
        vm.trace()
        assertEquals(DraftStep.PATH, vm.state.value.step)
        vm.state.first { it.route != null && it.computing.isEmpty() }
        vm.goTo(DraftStep.STAGES)
        vm.setKmPerDay(80)
        val s = vm.ready { it.stages.size > 1 }
        assertEquals(a.position to a.position, s.stages.first().plan.places.first().position to s.stages.last().plan.places.last().position)
        vm.save {}
        val journey = store.journeys.first { it.isNotEmpty() }.single()
        assertTrue(journey.loop && journey.trips.size == s.stages.size)
        vm.edit(journey)
        assertTrue(vm.state.value.loop)
        vm.leavePath()
        assertEquals("pas d'anciennes boucles", DraftStep.POINTS, vm.state.value.step)
    }

    @Test
    fun `un trajet devient la première étape`() = runTest(timeout = 10.seconds) {
        val vm = viewModel()
        val town = Place("Ville", "", at(20.0))
        vm.start(listOf(a, town))
        assertEquals(listOf(a, town, null), vm.state.value.stops.items.map { it.place })
        vm.editPoint(vm.state.value.stops.end.id); vm.choose(b)
        vm.goTo(DraftStep.PATH)
        vm.state.first { it.route != null && it.computing.isEmpty() }
        vm.goTo(DraftStep.STAGES)
        assertEquals("Ville", vm.ready().stages.first().plan.places.last().title)
    }

    @Test
    fun `tirer le tracé ajoute un passage, à sa place`() = runTest(timeout = 10.seconds) {
        val vm = viewModel()
        vm.atStages()
        vm.goTo(DraftStep.PATH)
        vm.pull(at(80.0), at(80.0, 2.2))
        vm.state.first { it.computing.isEmpty() && it.stops.items.size == 3 }
        vm.pull(at(20.0), at(20.0, 2.2))
        val s = vm.state.first { it.computing.isEmpty() && it.stops.items.size == 4 }
        assertEquals(listOf(0.0, 20.0, 80.0, 120.0), s.stops.waypoints()!!.map { ((it.lat - 45) / kmLat).roundToInt().toDouble() })
        vm.pull(at(100.0), at(100.0))
        assertEquals("relâché sur place", 4, vm.state.value.stops.items.size)
    }

    @Test
    fun `redécouper garde identifiants, remarques et arrêts voulus`() = runTest(timeout = 10.seconds) {
        val vm = viewModel()
        vm.setKmPerDay(35)
        vm.atStages()
        vm.toggleNight(1)
        vm.ready { it.nights.size == 1 }
        vm.save {}
        store.journeys.first { it.isNotEmpty() }
        store.journeys.value = store.journeys.value.map { j -> j.copy(trips = j.trips.mapIndexed { i, t -> if (i == 0) t.copy(note = "Eau") else t }) }
        vm.edit(store.journeys.value.single())
        assertEquals("on reprend la distance choisie", 35, vm.state.value.kmPerDay)
        assertEquals(listOf(40, 80, 120), vm.ready().km())
        vm.setKmPerDay(80)
        vm.ready { it.stages.size == 2 }
        vm.save {}
        val trips = store.journeys.first { it.single().trips.size == 2 }.single().trips
        assertEquals(listOf(1L, 2L), trips.map { it.id })
        assertEquals(listOf("Eau", ""), trips.map { it.note })
        assertEquals(StopKind.FIXED, trips.first().arrival)
    }

    @Test
    fun `sans accord rien n'est envoyé, un échec se dit et se retente`() = runTest(timeout = 10.seconds) {
        consents.value = NetworkConsents(routing = false, answered = true)
        val vm = viewModel()
        vm.editPoint(0); vm.choose(a)
        vm.editPoint(1); vm.choose(b)
        vm.goTo(DraftStep.PATH)
        assertEquals(false, vm.state.first { !it.routingAllowed }.routingAllowed)
        assertTrue(requests.isEmpty())
        failure = RoutingException.Unauthorized()
        vm.enableRouting()
        assertEquals(3, vm.state.first { it.failures.size == 3 }.failures.size)
        failure = null
        vm.retry()
        assertTrue(vm.state.first { it.route != null && it.computing.isEmpty() }.failures.isEmpty())
    }
}
