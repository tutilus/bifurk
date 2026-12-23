package fr.bifurk.data.routing

import fr.bifurk.data.net.NetworkModule
import fr.bifurk.data.settings.RoutingServer
import fr.bifurk.data.settings.RoutingServerStore
import fr.bifurk.model.LatLon
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.TrackPoint
import fr.bifurk.model.WaySpan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CachingRoutingEngineTest {
    private val servers = object : RoutingServerStore {
        override val routingServer = MutableStateFlow(RoutingServer("https://a.fr", "k"))
        override suspend fun saveRoutingServer(server: RoutingServer) {
            routingServer.value = server
        }
    }
    private val memory = object : RouteCache {
        val map = mutableMapOf<String, CachedTrack>()
        override suspend fun get(key: String) = map[key]
        override suspend fun put(key: String, track: RoutedTrack, now: Long) {
            map[key] = CachedTrack(track, now)
        }
    }
    private var calls = 0
    private var failure: RoutingException? = null
    private var version = "1"
    private var clock = 1_000_000L
    private val engine = CachingRoutingEngine(
        object : RoutingEngine {
            override suspend fun route(request: RouteRequest): RoutedTrack {
                calls++
                failure?.let { throw it }
                return RoutedTrack(emptyList(), emptyList(), calls)
            }
        },
        memory, servers, { version }, { clock },
    )
    private val request = RouteRequest(listOf(LatLon(48.0, 2.0), LatLon(49.0, 2.0)), "safe", mapOf("a" to "1", "b" to "2"))

    @Test
    fun `même demande, un seul calcul`() = runTest {
        assertEquals(1, engine.route(request).lengthM)
        assertEquals(1, engine.route(request.copy(overrides = mapOf("b" to "2", "a" to "1"))).lengthM)
        assertEquals(1, calls)
    }

    @Test
    fun `tout ce qui change le résultat relance le calcul`() = runTest {
        engine.route(request)
        engine.route(request.copy(waypoints = request.waypoints.reversed()))
        engine.route(request.copy(profile = "short"))
        engine.route(request.copy(overrides = mapOf("a" to "2")))
        version = "2"
        engine.route(request)
        servers.saveRoutingServer(RoutingServer("https://b.fr", "k"))
        engine.route(request)
        assertEquals(6, calls)
        servers.saveRoutingServer(RoutingServer("https://b.fr", "autre clé"))
        engine.route(request)
        assertEquals("la clé d'accès ne compte pas", 6, calls)
    }

    @Test
    fun `résultat trop ancien recalculé, ou repris et signalé si le serveur est injoignable`() = runTest {
        val computed = clock
        engine.route(request)
        clock += CachingRoutingEngine.MAX_AGE_MS + 1
        failure = RoutingException.Network(IOException())
        val old = engine.route(request)
        assertEquals(1, old.lengthM)
        assertEquals(computed, old.outdatedSince)
        failure = null
        val fresh = engine.route(request)
        assertEquals(3, fresh.lengthM)
        assertNull(fresh.outdatedSince)
    }

    @Test
    fun `une clé refusée n'est pas masquée par un ancien résultat`() = runTest {
        engine.route(request)
        clock += CachingRoutingEngine.MAX_AGE_MS + 1
        failure = RoutingException.Unauthorized()
        assertThrows(RoutingException.Unauthorized::class.java) { kotlinx.coroutines.runBlocking { engine.route(request) } }
    }

    @Test
    fun `un vrai tracé est relu à l'identique, et bien plus petit`() {
        val text = javaClass.getResource("/brouter/gare-de-lyon-court.geojson")!!.readText()
        val track = BRouterGeoJson.parse(NetworkModule.provideJson(), text)
        val bytes = TrackCodec.encode(track)
        assertEquals(track, TrackCodec.decode(bytes))
        assertTrue("${bytes.size} octets pour ${text.length}", bytes.size < text.length / 3)
    }

    @Test
    fun `altitude absente et coordonnées négatives conservées, contenu abîmé ignoré`() {
        val track = RoutedTrack(
            listOf(TrackPoint(-0.000001, -4.5, null), TrackPoint(48.123457, 2.0, -3.25)),
            listOf(WaySpan(0, 1, 20, mapOf("name" to "Allée d'été"), true)),
            20,
        )
        val bytes = TrackCodec.encode(track)
        assertEquals(track, TrackCodec.decode(bytes))
        assertNull(TrackCodec.decode(bytes.copyOf(bytes.size / 2)))
        assertNull(TrackCodec.decode(ByteArray(0)))
    }
}
