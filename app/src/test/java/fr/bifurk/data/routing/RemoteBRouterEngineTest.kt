package fr.bifurk.data.routing

import fr.bifurk.data.net.NetworkModule
import fr.bifurk.data.settings.RoutingServer
import fr.bifurk.data.settings.RoutingServerStore
import fr.bifurk.model.LatLon
import fr.bifurk.model.RouteRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.Credentials
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class RemoteBRouterEngineTest {
    private val server = MockWebServer()
    private val settings = object : RoutingServerStore {
        override val routingServer = MutableStateFlow(RoutingServer())
        override suspend fun saveRoutingServer(server: RoutingServer) {
            routingServer.value = server
        }
    }
    private val engine = RemoteBRouterEngine(NetworkModule.provideOkHttp(), NetworkModule.provideJson(), settings)
    private val request = RouteRequest(
        listOf(LatLon(48.8447, 2.3737), LatLon(48.85, 2.36)),
        profile = "trekking",
        overrides = mapOf("consider_traffic" to "1"),
    )
    private fun fixture() = javaClass.getResource("/brouter/gare-de-lyon-court.geojson")!!.readText()

    @Before
    fun setUp() {
        server.start()
        // MockWebServer écoute sur 127.0.0.1, seul hôte autorisé en HTTP avec 10.0.2.2.
        settings.routingServer.value = RoutingServer(server.url("/").toString().trimEnd('/'), "s3cr3t")
    }

    @After
    fun tearDown() = server.shutdown()

    private suspend inline fun <reified T : RoutingException> expect(noinline block: suspend () -> Unit): T {
        try {
            block()
        } catch (e: RoutingException) {
            assertTrue("attendu ${T::class.simpleName}, reçu $e", e is T)
            return e as T
        }
        fail("aucune exception")
        throw AssertionError()
    }

    @Test
    fun `la requête porte les points en lon,lat, le profil, les surcharges et la clé en Basic`() = runTest {
        server.enqueue(MockResponse().setBody(fixture()))
        val track = engine.route(request)
        val r = server.takeRequest()
        val url = r.requestUrl!!
        assertEquals("/brouter", url.encodedPath)
        assertEquals("2.373700,48.844700|2.360000,48.850000", url.queryParameter("lonlats"))
        assertEquals("trekking", url.queryParameter("profile"))
        assertEquals("geojson", url.queryParameter("format"))
        assertEquals("1", url.queryParameter("profile:consider_traffic"))
        assertEquals(Credentials.basic("bifurk", "s3cr3t"), r.getHeader("Authorization"))
        assertTrue("la clé ne doit pas apparaître dans l'URL", "s3cr3t" !in url.toString())
        assertEquals(1654, track.lengthM)
    }

    @Test
    fun `sans clé, pas d'en-tête Authorization`() = runTest {
        settings.routingServer.value = settings.routingServer.value.copy(apiKey = "")
        server.enqueue(MockResponse().setBody(fixture()))
        engine.route(request)
        assertNull(server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun `serveur dans un sous-chemin`() = runTest {
        settings.routingServer.value = RoutingServer(server.url("/bifurk").toString(), "k")
        server.enqueue(MockResponse().setBody(fixture()))
        engine.route(request)
        assertEquals("/bifurk/brouter", server.takeRequest().requestUrl!!.encodedPath)
    }

    @Test
    fun `401 et 403 signifient clé refusée`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        expect<RoutingException.Unauthorized> { engine.route(request) }
        server.enqueue(MockResponse().setResponseCode(403))
        expect<RoutingException.Unauthorized> { engine.route(request) }
    }

    @Test
    fun `429 signifie trop de demandes`() = runTest {
        server.enqueue(MockResponse().setResponseCode(429).setBody("Too Many Requests"))
        expect<RoutingException.TooManyRequests> { engine.route(request) }
    }

    @Test
    fun `zone non couverte`() = runTest {
        server.enqueue(MockResponse().setResponseCode(400).setBody("datafile E10_N40.rd5 not found"))
        val e = expect<RoutingException.OutOfArea> { engine.route(request) }
        assertTrue(e.message!!.contains("E10_N40.rd5"))
    }

    @Test
    fun `erreur serveur sans texte`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        val e = expect<RoutingException.Server> { engine.route(request) }
        assertTrue(e.message!!.contains("500"))
        assertTrue("un profil absent donne cette réponse", e.message!!.contains("profils de Bifurk"))
    }

    @Test
    fun `réponse illisible`() = runTest {
        server.enqueue(MockResponse().setBody("<html>proxy</html>"))
        expect<RoutingException.Server> { engine.route(request) }
    }

    @Test
    fun `serveur injoignable`() = runTest {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        expect<RoutingException.Network> { engine.route(request) }
    }

    @Test
    fun `aucun serveur réglé`() = runTest {
        settings.routingServer.value = RoutingServer()
        expect<RoutingException.NotConfigured> { engine.route(request) }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `HTTP refusé hors du serveur local, sans rien envoyer`() = runTest {
        settings.routingServer.value = RoutingServer("http://routage.exemple.fr", "s3cr3t")
        expect<RoutingException.NotConfigured> { engine.route(request) }
        assertEquals(0, server.requestCount)
    }
}
