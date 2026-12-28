package fr.bifurk.data.geocoding

import fr.bifurk.data.net.NetworkModule
import fr.bifurk.model.LatLon
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PhotonGeocoderTest {
    private val server = MockWebServer()
    private lateinit var geocoder: PhotonGeocoder

    @Before
    fun setUp() {
        server.start()
        geocoder = PhotonGeocoder(NetworkModule.provideOkHttp(), NetworkModule.provideJson(), server.url("/").toString())
    }

    @After
    fun tearDown() = server.shutdown()

    private fun body() = javaClass.getResource("/photon/paris.json")!!.readText()

    @Test
    fun `la requête porte le texte, la langue, la limite et une orientation arrondie`() = runTest {
        server.enqueue(MockResponse().setBody(body()))
        val places = geocoder.search("  gare de lyon ", near = LatLon(48.85671, 2.35199), limit = 5)
        val request = server.takeRequest()
        val url = request.requestUrl!!
        assertEquals("/api", url.encodedPath)
        assertEquals("gare de lyon", url.queryParameter("q"))
        assertEquals("5", url.queryParameter("limit"))
        assertEquals("fr", url.queryParameter("lang"))
        assertEquals("48.86", url.queryParameter("lat"))
        assertEquals("2.35", url.queryParameter("lon"))
        assertTrue(request.getHeader("User-Agent")!!.startsWith("Bifurk/"))
        assertEquals("Gare de Lyon", places.first().title)
    }

    @Test
    fun `commune d'une position arrondie`() = runTest {
        server.enqueue(MockResponse().setBody("""{"features":[{"properties":{"name":"Deux Rivières"},"geometry":{"coordinates":[3.7,47.67]}}]}"""))
        assertEquals("Deux Rivières", geocoder.town(LatLon(47.66123, 3.70987)))
        val url = server.takeRequest().requestUrl!!
        assertEquals("/reverse", url.encodedPath)
        assertEquals("47.66" to "3.71", url.queryParameter("lat") to url.queryParameter("lon"))
        server.enqueue(MockResponse().setBody("""{"features":[]}"""))
        assertNull(geocoder.town(LatLon(0.0, 0.0)))
    }

    @Test
    fun `sans orientation, ni lat ni lon`() = runTest {
        server.enqueue(MockResponse().setBody("""{"features":[]}"""))
        geocoder.search("rivoli")
        val url = server.takeRequest().requestUrl!!
        assertNull(url.queryParameter("lat"))
        assertNull(url.queryParameter("lon"))
    }

    @Test(expected = GeocodingException::class)
    fun `une erreur HTTP devient une GeocodingException`() = runTest {
        server.enqueue(MockResponse().setResponseCode(503))
        geocoder.search("rivoli")
    }

    @Test(expected = GeocodingException::class)
    fun `une réponse illisible devient une GeocodingException`() = runTest {
        server.enqueue(MockResponse().setBody("<html>maintenance</html>"))
        geocoder.search("rivoli")
    }
}
