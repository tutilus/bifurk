package fr.bifurk.ui.planning

import fr.bifurk.analysis.RouteAnalyzer
import fr.bifurk.analysis.SegmentClassifier
import fr.bifurk.data.export.GpxFile
import fr.bifurk.data.export.GpxFiles
import fr.bifurk.data.export.ReceivedFile
import fr.bifurk.data.geocoding.Geocoder
import fr.bifurk.data.geocoding.GeocodingException
import fr.bifurk.data.location.LocationException
import fr.bifurk.data.location.LocationSource
import fr.bifurk.data.settings.NetworkConsents
import fr.bifurk.data.net.NetworkModule
import fr.bifurk.data.routing.ProfileCatalog
import fr.bifurk.data.routing.RoutingEngine
import fr.bifurk.data.routing.RoutingException
import fr.bifurk.data.settings.BikeStore
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.data.settings.RoutingServer
import fr.bifurk.data.settings.RoutingServerStore
import fr.bifurk.data.trips.CurrentTrip
import fr.bifurk.data.trips.CurrentImport
import fr.bifurk.data.trips.CurrentTripStore
import fr.bifurk.data.trips.ImportStore
import fr.bifurk.data.trips.TripStore
import fr.bifurk.gpx.GpxOptions
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RouteVariant
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.TrackPoint
import fr.bifurk.model.Trip
import fr.bifurk.model.TripSummary
import kotlinx.coroutines.flow.MutableStateFlow
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class PlanningViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    private val gare = Place("Gare de Lyon", "75012 Paris", LatLon(48.8443, 2.3733))
    private val cloud = Place("Saint-Cloud", "92210", LatLon(48.8449, 2.2193))

    private class FakeGeocoder : Geocoder {
        val queries = mutableListOf<String>()
        var near: LatLon? = null
        var answer: () -> List<Place> = { emptyList() }
        override suspend fun search(query: String, near: LatLon?, limit: Int): List<Place> {
            queries += query
            this.near = near
            return answer()
        }
    }

    private class FakeConsents : ConsentStore {
        override val consents = MutableStateFlow(NetworkConsents())
        override suspend fun saveConsents(consents: NetworkConsents) {
            this.consents.value = consents
        }
    }

    private class FakeServers : RoutingServerStore {
        override val routingServer = MutableStateFlow(RoutingServer("https://routage.exemple.fr", "k"))
        override suspend fun saveRoutingServer(server: RoutingServer) {
            routingServer.value = server
        }
    }

    private class FakeEngine : RoutingEngine {
        val requests = mutableListOf<RouteRequest>()
        var answer: suspend (RouteRequest) -> RoutedTrack = { r ->
            RoutedTrack(r.waypoints.map { TrackPoint(it.lat, it.lon, 35.0) }, emptyList(), 14348)
        }
        override suspend fun route(request: RouteRequest): RoutedTrack {
            requests += request
            return answer(request)
        }
    }

    private val geocoder = FakeGeocoder()
    private val settings = FakeConsents()
    private val servers = FakeServers()
    private val engine = FakeEngine()
    private val catalog = ProfileCatalog.parse(
        NetworkModule.provideJson(),
        """{"variants":[{"id":"A","label":"Sûre","brf":"sure.brf"},{"id":"B","label":"Brève","brf":"breve.brf"}],
            "bikeOverrides":{"V":{"montee":"3"}}}""",
        """{"default":"V","gradeFactors":[{"grade":0,"factor":1}],
            "bikes":[{"id":"V","label":"Ville","flatKmh":18,"minKmh":5,"maxKmh":30},
            {"id":"R","label":"Route","flatKmh":36,"minKmh":5,"maxKmh":50}]}""",
    )
    private val analyzer = RouteAnalyzer(
        SegmentClassifier.parse(NetworkModule.provideJson(), File("src/main/assets/segment-classification.json").readText()),
    )
    private val sure = RouteVariant("A", "Sûre")
    private val breve = RouteVariant("B", "Brève")

    private val bikeStore = object : BikeStore {
        override val bikeId = MutableStateFlow<String?>(null)
        override suspend fun saveBike(id: String) {
            bikeId.value = id
        }
    }
    private class FakeTrips : TripStore {
        override val trips = MutableStateFlow<List<Trip>>(emptyList())
        private var nextId = 1L
        val tracks = mutableMapOf<Long, RoutedTrack>()
        override suspend fun track(id: Long) = tracks[id]
        override suspend fun create(name: String, places: List<Place>, bikeId: String, summary: TripSummary?, track: RoutedTrack?): Long {
            trips.value = listOf(Trip(nextId, name, places, bikeId, summary, imported = track != null)) + trips.value
            track?.let { tracks[nextId] = it }
            return nextId++
        }
        private fun change(id: Long, f: (Trip) -> Trip) {
            trips.value = trips.value.map { if (it.id == id) f(it) else it }
        }
        override suspend fun replace(id: Long, places: List<Place>, bikeId: String, summary: TripSummary?, track: RoutedTrack?) =
            change(id) { it.copy(places = places, bikeId = bikeId, summary = summary, imported = track != null) }
        override suspend fun setSummary(id: Long, summary: TripSummary) = change(id) { it.copy(summary = summary) }
        override suspend fun setNote(id: Long, note: String) = change(id) { it.copy(note = note) }
        override suspend fun rename(id: Long, name: String) = change(id) { it.copy(name = name) }
        override suspend fun delete(id: Long) {
            trips.value = trips.value.filter { it.id != id }
        }
        override suspend fun record(trip: Trip, track: RoutedTrack?) =
            create(trip.name, trip.places, trip.bikeId, trip.summary, track).also { id -> change(id) { it.copy(pinned = false) } }
        override suspend fun setPinned(id: Long, pinned: Boolean) = change(id) { it.copy(pinned = pinned) }
        override suspend fun clearHistory() {
            trips.value = trips.value.filter { it.pinned }
        }
    }
    private val trips = FakeTrips()
    private val current = object : CurrentTripStore {
        var trip: CurrentTrip? = null
        override suspend fun load() = trip
        override suspend fun save(trip: CurrentTrip) {
            this.trip = trip
        }
    }
    private val gpxFiles = object : GpxFiles {
        val written = mutableMapOf<String, String>()
        var broken = false
        override suspend fun save(uri: String, content: String) {
            if (broken) throw IOException("plein")
            written[uri] = content
        }
        override suspend fun share(fileName: String, content: String): String {
            save(fileName, content)
            return "content://$fileName"
        }
        override suspend fun shareAll(files: List<GpxFile>) = files.map { share(it.name, it.content) }
        override suspend fun saveAll(folder: String, files: List<GpxFile>) = files.forEach { save("$folder/${it.name}", it.content) }
        override suspend fun read(uri: String) =
            ReceivedFile("Balade.gpx", (written[uri] ?: throw IOException("absent")).toByteArray())
    }
    private val imports = object : ImportStore {
        var current: CurrentImport? = null
        override suspend fun load() = current
        override suspend fun save(current: CurrentImport?) {
            this.current = current
        }
    }
    private var locate: () -> LatLon = { throw LocationException("désactivée") }
    private val locations = object : LocationSource {
        override suspend fun current() = locate()
    }
    private val PlanningViewModel.first get() = state.value.stops.start.id
    private val PlanningViewModel.last get() = state.value.stops.end.id

    private fun PlanningViewModel.states() =
        (state.value.route as RouteState.Variants).items.associate { it.variant to it.state }
    private fun PlanningViewModel.allReady() = states().values.all { it is VariantState.Ready }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun viewModel(geocoding: Boolean = true, routing: Boolean = true): PlanningViewModel {
        settings.saveConsents(NetworkConsents(geocoding = geocoding, routing = routing, answered = true))
        return PlanningViewModel(geocoder, settings, servers, engine, catalog, analyzer, locations, bikeStore, trips, current, gpxFiles, imports)
    }

    private fun PlanningViewModel.choose(start: Place, end: Place) {
        edit(first); select(start)
        edit(last); select(end)
    }

    @Test
    fun `le calcul part quand départ et arrivée sont connus`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.edit(vm.first); vm.select(gare)
        advanceUntilIdle()
        assertEquals(RouteState.Idle, vm.state.value.route)
        vm.edit(vm.last); vm.select(cloud)
        advanceUntilIdle()
        val ends = listOf(gare.position, cloud.position)
        assertEquals(
            listOf(RouteRequest(ends, "sure", mapOf("montee" to "3")), RouteRequest(ends, "breve", mapOf("montee" to "3"))),
            engine.requests,
        )
        assertTrue(vm.allReady())
    }

    @Test
    fun `les variantes partent ensemble et s'affichent dès qu'elles sont prêtes`() = scope.runTest {
        val vm = viewModel()
        val gates = mapOf("sure" to CompletableDeferred<RoutedTrack>(), "breve" to CompletableDeferred())
        engine.answer = { gates.getValue(it.profile).await() }
        advanceUntilIdle()
        vm.choose(gare, cloud)
        advanceUntilIdle()
        assertEquals(2, engine.requests.size)
        assertEquals(mapOf(sure to VariantState.Loading, breve to VariantState.Loading), vm.states())

        val track = RoutedTrack(emptyList(), emptyList(), 12700)
        gates.getValue("breve").complete(track)
        advanceUntilIdle()
        assertEquals(mapOf(sure to VariantState.Loading, breve to VariantState.Ready(track, analyzer.analyze(track, catalog.speeds(catalog.defaultBike)))), vm.states())
        assertNull("la variante sélectionnée n'est pas encore prête", vm.state.value.selectedRoute)
        vm.selectVariant(breve)
        assertEquals(track, vm.state.value.selectedRoute?.track)
    }

    @Test
    fun `toucher un tracé sélectionne sa variante, un identifiant inconnu est ignoré`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.choose(gare, cloud)
        advanceUntilIdle()
        assertEquals(listOf(sure, breve), vm.state.value.readyRoutes.map { it.first })
        vm.selectVariant("B")
        assertEquals(breve, vm.state.value.selectedVariant)
        vm.selectVariant("Z")
        assertEquals(breve, vm.state.value.selectedVariant)
        val items = (vm.state.value.route as RouteState.Variants).items
        assertEquals("tracés identiques signalés, sauf sur le premier", listOf(null, sure), items.map { it.sameAs })
        vm.setColoring(RouteColoring.WAY_TYPE)
        vm.reverse()
        advanceUntilIdle()
        assertEquals("conservé au recalcul", RouteColoring.WAY_TYPE, vm.state.value.coloring)
    }

    @Test
    fun `le repère se place depuis le profil ou la carte, et disparaît quand le tracé change`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.setCursor(100.0)
        assertNull("aucun tracé", vm.state.value.cursorM)
        vm.choose(gare, cloud)
        advanceUntilIdle()

        vm.setCursor(1_200.0)
        assertEquals(1_200.0, vm.state.value.cursorM!!, 0.0)
        vm.setColoring(RouteColoring.SLOPE)
        vm.selectVariant(sure)
        assertEquals("même variante, même repère", 1_200.0, vm.state.value.cursorM!!, 0.0)
        vm.setCursor(gare.position)
        assertEquals(0.0, vm.state.value.cursorM!!, 0.1)

        vm.selectVariant(breve)
        assertNull(vm.state.value.cursorM)
        vm.setCursor(500.0)
        vm.clearCursor()
        assertNull(vm.state.value.cursorM)
        vm.setCursor(500.0)
        vm.reverse()
        advanceUntilIdle()
        assertNull("trajet recalculé", vm.state.value.cursorM)
    }

    @Test
    fun `l'échec d'une variante laisse les autres utilisables`() = scope.runTest {
        val vm = viewModel()
        val ok = engine.answer
        engine.answer = { if (it.profile == "breve") throw RoutingException.Server("délai dépassé") else ok(it) }
        advanceUntilIdle()
        vm.choose(gare, cloud)
        advanceUntilIdle()
        assertTrue(vm.states()[sure] is VariantState.Ready)
        assertEquals(VariantState.Failed("délai dépassé", settingsHint = false), vm.states()[breve])
        assertNull((vm.state.value.route as RouteState.Variants).commonFailure)
    }

    @Test
    fun `la variante choisie est conservée au recalcul, et un calcul dépassé est abandonné`() = scope.runTest {
        val vm = viewModel()
        val ok = engine.answer
        engine.answer = { CompletableDeferred<RoutedTrack>().await() }
        advanceUntilIdle()
        assertEquals(sure, vm.state.value.selectedVariant)
        vm.choose(gare, cloud)
        vm.selectVariant(breve)
        advanceUntilIdle()
        engine.answer = ok
        vm.reverse()
        advanceUntilIdle()
        assertEquals(breve, vm.state.value.selectedVariant)
        assertEquals(cloud.position.lat, vm.state.value.selectedRoute!!.track.points.first().lat, 0.0)
    }

    @Test
    fun `inverser relance le calcul dans l'autre sens`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.choose(gare, cloud)
        advanceUntilIdle()
        vm.reverse()
        advanceUntilIdle()
        assertEquals(listOf(cloud.position, gare.position), engine.requests.last().waypoints)
    }

    @Test
    fun `sans consentement ou sans serveur, aucun calcul`() = scope.runTest {
        val vm = viewModel(routing = false)
        advanceUntilIdle()
        vm.choose(gare, cloud)
        advanceUntilIdle()
        assertEquals(RouteState.NeedsConsent, vm.state.value.route)

        servers.routingServer.value = RoutingServer()
        vm.enableRouting()
        advanceUntilIdle()
        assertEquals(RouteState.NeedsServer, vm.state.value.route)
        assertTrue(engine.requests.isEmpty())

        servers.routingServer.value = RoutingServer("https://routage.exemple.fr", "k")
        advanceUntilIdle()
        assertTrue(vm.allReady())
    }

    @Test
    fun `clé refusée, renvoi vers les réglages, et réessayer relance le calcul`() = scope.runTest {
        val vm = viewModel()
        engine.answer = { throw RoutingException.Unauthorized() }
        advanceUntilIdle()
        vm.choose(gare, cloud)
        advanceUntilIdle()
        val failed = (vm.state.value.route as RouteState.Variants).commonFailure!!
        assertTrue(failed.settingsHint)

        engine.answer = { r -> RoutedTrack(r.waypoints.map { TrackPoint(it.lat, it.lon, null) }, emptyList(), 1) }
        vm.retryRoute()
        advanceUntilIdle()
        assertEquals(4, engine.requests.size)
        assertTrue(vm.allReady())
    }

    @Test
    fun `la recherche attend la fin de la frappe et n'envoie que la dernière saisie`() = scope.runTest {
        val vm = viewModel()
        geocoder.answer = { listOf(gare) }
        advanceUntilIdle()
        vm.edit(vm.first)
        vm.onQueryChange("gar")
        advanceTimeBy(100)
        vm.onQueryChange("gare de")
        advanceTimeBy(100)
        vm.onQueryChange("gare de lyon")
        advanceUntilIdle()
        assertEquals(listOf("gare de lyon"), geocoder.queries)
        assertEquals(SearchState.Results(listOf(gare)), vm.state.value.search)
    }

    @Test
    fun `moins de trois caractères, rien n'est envoyé`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.edit(vm.first)
        vm.onQueryChange("ga ")
        advanceUntilIdle()
        assertTrue(geocoder.queries.isEmpty())
        assertEquals(SearchState.TooShort, vm.state.value.search)
    }

    @Test
    fun `sans consentement rien n'est envoyé, et l'activer relance la recherche`() = scope.runTest {
        val vm = viewModel(geocoding = false)
        advanceUntilIdle()
        vm.edit(vm.last)
        vm.onQueryChange("saint-cloud")
        advanceUntilIdle()
        assertTrue(geocoder.queries.isEmpty())

        geocoder.answer = { listOf(cloud) }
        vm.enableGeocoding()
        advanceUntilIdle()
        assertTrue(settings.consents.first().geocoding)
        assertEquals(listOf("saint-cloud"), geocoder.queries)
        assertEquals(SearchState.Results(listOf(cloud)), vm.state.value.search)
    }

    @Test
    fun `la recherche est orientée par le centre de la carte`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.onMapMoved(LatLon(45.76, 4.84))
        vm.edit(vm.first)
        vm.onQueryChange("bellecour")
        advanceUntilIdle()
        assertEquals(LatLon(45.76, 4.84), geocoder.near)
    }

    @Test
    fun `choisir un lieu remplit le champ édité et replie le panneau`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.edit(vm.last)
        vm.select(cloud)
        val s = vm.state.value
        assertEquals(cloud, s.stops.end.place)
        assertNull(s.stops.start.place)
        assertNull(s.editing)
        assertEquals("", s.query)
    }

    @Test
    fun `inverser échange départ et arrivée`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.edit(vm.first); vm.select(gare)
        vm.edit(vm.last); vm.select(cloud)
        vm.reverse()
        assertEquals(cloud, vm.state.value.stops.start.place)
        assertEquals(gare, vm.state.value.stops.end.place)
    }

    @Test
    fun `une panne réseau donne un message, sans plantage`() = scope.runTest {
        val vm = viewModel()
        geocoder.answer = { throw GeocodingException("503") }
        advanceUntilIdle()
        vm.edit(vm.first)
        vm.onQueryChange("rivoli")
        advanceUntilIdle()
        assertTrue(vm.state.value.search is SearchState.Failed)
    }

    @Test
    fun `aucun résultat`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.edit(vm.first)
        vm.onQueryChange("zzzzzz")
        advanceUntilIdle()
        assertEquals(SearchState.NoResult, vm.state.value.search)
    }

    @Test
    fun `une étape ajoutée entre dans le calcul, abandonnée elle disparaît`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.choose(gare, cloud)
        advanceUntilIdle()
        val before = engine.requests.size
        vm.addStep()
        vm.cancelEdit()
        advanceUntilIdle()
        assertEquals(2, vm.state.value.stops.items.size)
        assertEquals("une étape vide ne relance pas le calcul", before, engine.requests.size)

        val tour = Place("Tour Eiffel", "", LatLon(48.8584, 2.2945))
        vm.addStep()
        vm.select(tour)
        advanceUntilIdle()
        assertEquals(listOf(gare, tour, cloud).map { it.position }, engine.requests.last().waypoints)
        vm.moveStop(1, 0)
        advanceUntilIdle()
        assertEquals(listOf(tour, gare, cloud).map { it.position }, engine.requests.last().waypoints)
    }

    @Test
    fun `placer un point au centre de la carte, sans l'envoyer au géocodeur`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        val center = LatLon(48.85, 2.30)
        vm.onMapMoved(center)
        vm.edit(vm.first)
        vm.startPicking()
        assertNull(vm.state.value.editing)
        assertEquals(vm.first, vm.state.value.picking)
        vm.confirmPicking()
        advanceUntilIdle()
        assertNull(vm.state.value.picking)
        assertEquals(center, vm.state.value.stops.start.place?.position)
        assertTrue(geocoder.queries.isEmpty())
    }

    @Test
    fun `un point d'intérêt devient une étape là où le trajet passe devant`() = scope.runTest {
        val vm = viewModel()
        vm.choose(gare, cloud)
        advanceUntilIdle()
        fun near(share: Double) = Place(
            "Point $share", "",
            LatLon(
                gare.position.lat + (cloud.position.lat - gare.position.lat) * share + 0.001,
                gare.position.lon + (cloud.position.lon - gare.position.lon) * share,
            ),
        )
        vm.addNearRoute(near(0.7))
        advanceUntilIdle()
        vm.addNearRoute(near(0.3))
        advanceUntilIdle()
        assertEquals(
            listOf(gare.title, "Point 0.3", "Point 0.7", cloud.title),
            vm.state.value.stops.items.map { it.place?.title },
        )
    }

    @Test
    fun `tirer le tracé ajoute une étape à sa place, que l'on peut retirer`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.pullRoute(gare.position, cloud.position)
        assertEquals("aucun tracé", 2, vm.state.value.stops.items.size)

        // Boucle : gare, nord, est, gare.
        val north = LatLon(48.90, 2.3733)
        val east = LatLon(48.90, 2.45)
        vm.choose(gare, gare)
        vm.addFromMap(north)
        advanceUntilIdle()
        vm.pullRoute(LatLon(48.87, 2.3733), east)
        advanceUntilIdle()
        assertEquals(4, vm.state.value.stops.items.size)
        assertTrue(east in vm.state.value.stops.waypoints()!!)
        assertEquals(vm.state.value.stops.waypoints(), engine.requests.last().waypoints)

        // Sur le dernier tronçon : juste avant l'arrivée, et sur le tracé si le doigt n'a pas bougé.
        val before = vm.state.value.stops.waypoints()!!
        val a = before[before.lastIndex - 1]
        val b = before.last()
        val middle = LatLon((a.lat + b.lat) / 2, (a.lon + b.lon) / 2)
        vm.pullRoute(middle, middle)
        val stops = vm.state.value.stops
        assertEquals(before.dropLast(1), stops.waypoints()!!.take(3))
        assertEquals(middle.lat, stops.items[3].place!!.position.lat, 1e-6)
        assertEquals(middle.lon, stops.items[3].place!!.position.lon, 1e-6)
        vm.removeStop(stops.items[3].id)
        assertEquals(before, vm.state.value.stops.waypoints())
    }

    @Test
    fun `déplacer un marqueur relance le calcul`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.choose(gare, cloud)
        advanceUntilIdle()
        val moved = LatLon(48.86, 2.21)
        vm.moveMarker(vm.last, moved)
        advanceUntilIdle()
        assertEquals(listOf(gare.position, moved), engine.requests.last().waypoints)
    }

    @Test
    fun `changer de vélo est mémorisé et relance le calcul avec ses réglages et ses vitesses`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals("vélo par défaut", "V", vm.state.value.bike?.id)
        vm.choose(gare, cloud)
        advanceUntilIdle()
        val city = vm.state.value.selectedRoute!!.stats.durationS
        vm.selectBike(vm.state.value.bikes.last())
        advanceUntilIdle()
        assertEquals("R", bikeStore.bikeId.value)
        assertEquals(4, engine.requests.size)
        assertTrue("réglages propres à l'autre vélo", engine.requests.last().overrides.isEmpty())
        assertEquals(city / 2.0, vm.state.value.selectedRoute!!.stats.durationS.toDouble(), 1.0)
    }

    @Test
    fun `vélo mémorisé repris au lancement, vélo disparu du catalogue remplacé par défaut`() = scope.runTest {
        bikeStore.bikeId.value = "R"
        assertEquals("R", viewModel().also { advanceUntilIdle() }.state.value.bike?.id)
        bikeStore.bikeId.value = "TANDEM"
        assertEquals("V", viewModel().also { advanceUntilIdle() }.state.value.bike?.id)
    }

    @Test
    fun `ma position remplit le champ, ou explique l'échec`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.edit(vm.first)
        vm.useMyLocation()
        advanceUntilIdle()
        assertEquals(LocationState.Failed("désactivée"), vm.state.value.location)
        assertEquals("le panneau reste ouvert", vm.first, vm.state.value.editing)

        locate = { gare.position }
        vm.useMyLocation()
        advanceUntilIdle()
        assertEquals(gare.position, vm.state.value.stops.start.place?.position)
        assertNull(vm.state.value.editing)
        assertEquals(LocationState.Idle, vm.state.value.location)
    }

    @Test
    fun `le trajet en cours est retrouvé au redémarrage`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.choose(gare, cloud)
        vm.selectVariant(breve)
        vm.saveTrip("Travail")
        advanceUntilIdle()

        val again = viewModel()
        advanceUntilIdle()
        val s = again.state.value
        assertEquals(listOf(gare, cloud), s.stops.items.map { it.place })
        assertEquals(breve, s.selectedVariant)
        assertEquals("Travail", s.openedTrip?.name)
        assertTrue(!s.unsaved && again.allReady())
    }

    @Test
    fun `un trajet commencé avant la fin du chargement n'est pas écrasé`() = scope.runTest {
        current.trip = CurrentTrip(listOf(gare, cloud), null, null)
        val vm = viewModel()
        vm.edit(vm.first); vm.select(cloud)
        advanceUntilIdle()
        assertEquals(listOf(cloud, null), vm.state.value.stops.items.map { it.place })
    }

    @Test
    fun `enregistrer, modifier, mettre à jour, supprimer`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.saveTrip("Vide")
        vm.choose(gare, cloud)
        advanceUntilIdle()
        assertTrue(vm.state.value.unsaved)
        vm.saveTrip("  Travail ")
        advanceUntilIdle()
        val saved = trips.trips.value.single()
        assertEquals("Travail", saved.name)
        assertEquals("A" to 14348, saved.summary?.run { variantId to distanceM })
        assertTrue(!vm.state.value.unsaved)

        vm.reverse()
        advanceUntilIdle()
        assertTrue(vm.state.value.unsaved)
        vm.updateTrip()
        advanceUntilIdle()
        assertEquals(listOf(cloud, gare), trips.trips.value.single().places)
        assertTrue(!vm.state.value.unsaved)

        vm.deleteTrip(saved.id)
        advanceUntilIdle()
        assertTrue("reste affiché, à enregistrer de nouveau", vm.state.value.unsaved)
        assertNull(vm.state.value.tripId)
    }

    @Test
    fun `ouvrir un trajet reprend ses points, son vélo et sa variante en un seul calcul`() = scope.runTest {
        val id = trips.create("Retour", listOf(cloud, gare), "R", TripSummary("B", 1, 1, null))
        val vm = viewModel()
        advanceUntilIdle()
        vm.openTrip(vm.state.value.trips.single())
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(id, s.tripId)
        assertEquals("R", s.bike?.id)
        assertEquals("R", bikeStore.bikeId.value)
        assertEquals(breve, s.selectedVariant)
        assertTrue(!s.unsaved)
        assertEquals("une requête par variante", 2, engine.requests.size)

        vm.newTrip()
        advanceUntilIdle()
        assertEquals(RouteState.Idle, vm.state.value.route)
        assertNull(vm.state.value.tripId)
        assertEquals(1, trips.trips.value.size)
    }

    @Test
    fun `un trajet affiché suit sa version enregistrée, sauf s'il est modifié`() = scope.runTest {
        val vm = viewModel()
        val id = trips.create("Étape", listOf(gare, cloud), "V", TripSummary("B", 1, 2, 3))
        advanceUntilIdle()
        vm.openTrip(trips.trips.value.single())
        advanceUntilIdle()
        val moved = Place("Quai", "", LatLon(48.9, 2.3))
        trips.replace(id, listOf(gare, moved), "V", TripSummary("B", 4, 5, 6))
        advanceUntilIdle()
        assertEquals(listOf(gare, moved), vm.state.value.savedPlaces)
        assertEquals(false to breve, vm.state.value.unsaved to vm.state.value.selectedVariant)
        assertTrue(!vm.state.value.changed)
        vm.selectVariant(sure)
        assertTrue("une autre variante s'enregistre aussi", vm.state.value.changed && !vm.state.value.unsaved)
        vm.moveMarker(vm.last, cloud.position)
        advanceUntilIdle()
        val mine = vm.state.value.savedPlaces
        trips.replace(id, listOf(cloud, moved), "V", null)
        advanceUntilIdle()
        assertEquals("les changements en cours restent", mine, vm.state.value.savedPlaces)
    }

    @Test
    fun `un trajet remplacé passe dans l'historique, d'où on peut le conserver`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.newTrip()
        advanceUntilIdle()
        assertTrue("un trajet vide n'y va pas", trips.trips.value.isEmpty())
        vm.choose(gare, cloud)
        advanceUntilIdle()
        vm.newTrip()
        advanceUntilIdle()
        val recorded = trips.trips.value.single()
        assertEquals(false to "Gare de Lyon – Saint-Cloud", recorded.pinned to recorded.name)
        vm.openTrip(recorded)
        advanceUntilIdle()
        vm.newTrip()
        advanceUntilIdle()
        assertEquals("rouvert sans changement, il n'y est qu'une fois", 1, trips.trips.value.size)
        vm.openTrip(recorded)
        advanceUntilIdle()
        vm.keepTrip()
        advanceUntilIdle()
        assertTrue(trips.trips.value.single().pinned)
        vm.reverse()
        advanceUntilIdle()
        vm.shareGpx(GpxOptions())
        advanceUntilIdle()
        assertEquals("exporté : gardé aussi", 2, trips.trips.value.size)
        assertTrue(!vm.state.value.unsaved)
        vm.clearHistory()
        advanceUntilIdle()
        assertEquals(1, trips.trips.value.size)
    }

    @Test
    fun `nouvelle étape depuis l'arrivée de la précédente`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.newTrip(cloud)
        vm.edit(vm.last); vm.select(gare)
        advanceUntilIdle()
        var saved: Long? = null
        vm.saveTrip(vm.state.value.suggestedName) { saved = it }
        advanceUntilIdle()
        assertEquals(trips.trips.value.single().id, saved)
        assertEquals(listOf(cloud, gare), trips.trips.value.single().places)
    }

    @Test
    fun `enregistré avant la fin du calcul, un trajet reçoit ses chiffres ensuite`() = scope.runTest {
        val gate = CompletableDeferred<Unit>()
        val ok = engine.answer
        engine.answer = { gate.await(); ok(it) }
        val vm = viewModel()
        advanceUntilIdle()
        vm.choose(gare, cloud)
        vm.saveTrip("Travail")
        advanceUntilIdle()
        assertNull(trips.trips.value.single().summary)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(14348, trips.trips.value.single().summary?.distanceM)
    }

    /** L'écriture du GPX quitte le répartiteur de test : on attend son résultat. */
    private suspend fun PlanningViewModel.exportResult() =
        state.first { it.export != ExportState.Working && it.export != ExportState.Idle }.export

    @Test
    fun `l'export porte sur la variante sélectionnée et porte son nom`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.choose(gare, cloud)
        advanceUntilIdle()
        vm.selectVariant(breve)
        vm.shareGpx(GpxOptions())
        val file = "Gare de Lyon – Saint-Cloud – Brève.gpx"
        assertEquals(ExportState.ReadyToShare("content://$file"), vm.exportResult())
        assertTrue("<trkpt" in gpxFiles.written.getValue(file))

        vm.closeExport()
        vm.saveTrip("Travail")
        advanceUntilIdle()
        assertEquals("Travail – Brève", vm.state.value.exportName)
        vm.saveGpx("content://doc", GpxOptions())
        assertEquals(ExportState.Saved, vm.exportResult())
        assertTrue("<name>Travail – Brève</name>" in gpxFiles.written.getValue("content://doc"))
    }

    @Test
    fun `un export impossible est signalé`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.saveGpx("content://doc", GpxOptions())
        assertTrue("aucun tracé", vm.state.value.export is ExportState.Failed)
        vm.choose(gare, cloud)
        advanceUntilIdle()
        gpxFiles.broken = true
        vm.saveGpx("content://doc", GpxOptions())
        assertTrue("écriture refusée", vm.exportResult() is ExportState.Failed)
    }

    /** Tracé en équerre : 11 km vers le nord, puis 7 km vers l'est. */
    private fun square(name: String? = "Loire") = (0..100).map { 48.0 + it * 0.001 to 2.0 }.plus((1..100).map { 48.1 to 2.0 + it * 0.001 })
        .joinToString("", "<gpx><wpt lat=\"48.0001\" lon=\"2.0\"><name>Gare</name></wpt><trk>${name?.let { "<name>$it</name>" }.orEmpty()}<trkseg>", "</trkseg></trk></gpx>") {
            (lat, lon) -> "<trkpt lat=\"$lat\" lon=\"$lon\"><ele>35</ele></trkpt>"
        }

    /** La lecture quitte le répartiteur de test : on attend son résultat. */
    private suspend fun PlanningViewModel.import(content: String): ImportState {
        gpxFiles.written["content://gpx"] = content
        importGpx("content://gpx")
        return state.first { it.importing != ImportState.Reading }.importing
    }

    @Test
    fun `un tracé importé s'affiche tel quel, sans réseau ni accord, et ne se modifie pas`() = scope.runTest {
        val vm = viewModel(routing = false)
        assertEquals(ImportState.Idle, vm.import(square()))
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals(listOf("Gare", "Point 48.1000, 2.1000"), s.stops.items.map { it.place?.title })
        assertEquals(listOf(IMPORTED), (s.route as RouteState.Variants).items.map { it.variant })
        assertEquals(201, s.selectedRoute!!.track.points.size)
        assertEquals(18_550.0, s.selectedRoute!!.stats.distanceM.toDouble(), 100.0)
        assertNull(s.selectedRoute!!.stats.classes.safeRatio)
        assertEquals("Loire" to RouteColoring.SLOPE, s.exportName to s.coloring)
        vm.reverse(); vm.addStep(); vm.edit(vm.first); vm.removeStop(vm.last); vm.addFromMap(cloud.position)
        vm.moveMarker(vm.first, cloud.position); vm.pullRoute(LatLon(48.05, 2.0), cloud.position); vm.addNearRoute(cloud)
        advanceUntilIdle()
        assertEquals(s.stops, vm.state.value.stops)
        assertTrue(engine.requests.isEmpty())
        // Le premier import passe dans l'historique, sans rien demander.
        assertEquals(ImportState.Idle, vm.import(square(name = null)))
        vm.closeImport()
        assertEquals("Balade", vm.state.value.suggestedName)
    }

    @Test
    fun `recalculer suit la forme du tracé et garde l'original pour comparer`() = scope.runTest {
        val vm = viewModel()
        vm.import(square())
        advanceUntilIdle()
        vm.recalculate()
        advanceUntilIdle()
        val s = vm.state.value
        assertEquals("un seul coude, une seule étape", 3, s.stops.items.size)
        assertEquals(LatLon(48.1, 2.0), s.stops.items[1].place?.position)
        assertEquals(listOf(sure, breve, IMPORTED), (s.route as RouteState.Variants).items.map { it.variant })
        assertEquals(sure, s.selectedVariant)
        vm.reverse()
        assertTrue(s.stops != vm.state.value.stops)
        vm.selectVariant(IMPORTED.id)
        assertEquals("Loire", vm.state.value.suggestedName)
        vm.showImported()
        assertTrue(vm.state.value.locked)
        assertEquals(2, vm.state.value.stops.items.size)
    }

    @Test
    fun `un tracé importé s'enregistre, se rouvre et survit au redémarrage`() = scope.runTest {
        val vm = viewModel()
        vm.import(square())
        advanceUntilIdle()
        val again = viewModel()
        advanceUntilIdle()
        assertTrue(again.state.value.locked && again.state.value.unsaved)
        assertEquals(IMPORTED, again.state.value.selectedVariant)
        again.saveTrip("Mon import")
        advanceUntilIdle()
        val trip = again.state.value.openedTrip!!
        assertTrue(trip.imported && !again.state.value.unsaved)
        again.newTrip()
        advanceUntilIdle()
        assertNull(imports.current)
        assertEquals(sure, again.state.value.selectedVariant)
        again.openTrip(trip)
        advanceUntilIdle()
        assertEquals(201, again.state.value.selectedRoute!!.track.points.size)
        assertTrue(!again.state.value.unsaved)
        again.recalculate()
        advanceUntilIdle()
        assertTrue("variante de Bifurk : autre trajet", again.state.value.unsaved)
        assertEquals(2, engine.requests.size)
    }

    @Test
    fun `un import refusé ou impossible laisse le trajet en place`() = scope.runTest {
        val vm = viewModel()
        advanceUntilIdle()
        vm.choose(gare, cloud)
        advanceUntilIdle()
        assertTrue(vm.import("<kml/>") is ImportState.Message)
        vm.closeImport()
        vm.importGpx("content://absent")
        assertTrue(vm.state.first { it.importing != ImportState.Reading }.importing is ImportState.Message)
        assertEquals(listOf(gare, cloud), vm.state.value.stops.items.map { it.place })
        assertNull(vm.state.value.imported)
    }
}
