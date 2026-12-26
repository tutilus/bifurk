package fr.bifurk.data.poi

import fr.bifurk.data.net.NetworkModule
import fr.bifurk.model.LatLon
import fr.bifurk.model.TrackPoint
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.GZIPOutputStream

class FilePoiStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val categories = parsePoiCategories(NetworkModule.provideJson(), File("../poi/categories.json").readText())
    private val track = listOf(TrackPoint(46.83, 3.46, null), TrackPoint(46.83, 3.56, null))
    private var time = 1_000_000_000L
    private lateinit var store: FilePoiStore

    // Deux points près du trajet, dans le désordre, un trop loin et une catégorie inconnue de l'application.
    private val content = "bifurk-poi\t1\t2026-12-25\t4\twater,castle,cafe\n" +
        "2\t4683100\t355000\t\tCafé du Port\tMo-Fr 08:00-18:00\n" +
        "0\t-50\t-5000\t?\t\t\n" +
        "0\t100000\t0\t\t\t\n" +
        "1\t-100000\t0\t\tChâteau\t\n"

    @Before
    fun setUp() {
        server.start()
        store = FilePoiStore(NetworkModule.provideOkHttp(), server.url("/poi.gz").toString(), File(tmp.root, "poi/f.gz"), categories) { time }
    }

    @After
    fun tearDown() = server.shutdown()

    private fun serve(text: String) {
        val bytes = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray()) } }
        server.enqueue(MockResponse().setBody(Buffer().write(bytes.toByteArray())))
    }

    private suspend fun assertDownloadFails() = try {
        store.download()
        fail("échec attendu")
    } catch (e: IOException) {
        assertTrue(File(tmp.root, "poi").listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test
    fun `les points proches viennent dans l'ordre du trajet`() = runTest {
        assertNull(store.age())
        serve(content)
        store.download()
        val found = store.around(track, 1_000, categories.toSet())
        assertEquals(listOf("Point d'eau", "Café du Port"), found.map { it.poi.title })
        val (water, cafe) = found
        assertTrue(water.poi.uncertain)
        assertNull(water.poi.hours)
        assertEquals("Mo-Fr 08:00-18:00", cafe.poi.hours)
        assertEquals(111.0, cafe.gapM, 2.0)
        assertEquals(6_848.0, cafe.distanceM, 15.0)
    }

    @Test
    fun `distance et catégories limitent la recherche`() = runTest {
        serve(content)
        store.download()
        assertEquals(listOf("water"), store.around(track, 80, categories.toSet()).map { it.poi.category.id })
        assertEquals(listOf("cafe"), store.around(track, 1_000, categories.filter { it.id == "cafe" }.toSet()).map { it.poi.category.id })
    }

    @Test
    fun `une potabilité inconnue ne compte pas comme un passage`() = runTest {
        val water = categories.first { it.id == "water" }
        serve(content)
        store.download()
        assertTrue(store.passes(track, 1_000, water).isEmpty())
        serve(content.replace("?", ""))
        store.download()
        assertEquals(listOf(3_040.0), store.passes(track, 1_000, water).map { Math.round(it / 20) * 20.0 })
    }

    @Test
    fun `un fichier sans la catégorie ne dit pas qu'il n'y a rien`() = runTest {
        val campsite = categories.first { it.id == "campsite" }
        val end = LatLon(46.83, 3.56)
        serve(content)
        store.download()
        assertNull(store.hasNear(end, 5_000, campsite))
        serve(content.replace("cafe", "campsite"))
        store.download()
        assertEquals(true, store.hasNear(end, 5_000, campsite))
        assertEquals(false, store.hasNear(end, 500, campsite))
    }

    @Test
    fun `une mise à jour ratée garde le fichier précédent et son ancienneté`() = runTest {
        serve(content)
        store.download()
        time += 5_000
        server.enqueue(MockResponse().setResponseCode(404))
        assertDownloadFails()
        serve(content.replace("\t4\twater", "\t5\twater"))
        assertDownloadFails()
        serve("autre chose")
        assertDownloadFails()
        serve(content.replace("bifurk-poi\t1", "bifurk-poi\t2"))
        assertDownloadFails()
        server.enqueue(MockResponse().setBody("pas du gzip"))
        assertDownloadFails()
        assertEquals(5_000L, store.age())
        assertEquals(2, store.around(track, 1_000, categories.toSet()).size)
    }

    @Test
    fun `le fichier n'est lu qu'une fois, et une mise à jour remplace les points`() = runTest {
        serve(content)
        store.download()
        val file = File(tmp.root, "poi/f.gz")
        val other = FilePoiStore(NetworkModule.provideOkHttp(), server.url("/poi.gz").toString(), file, categories) { time }
        assertEquals(2, other.around(track, 1_000, categories.toSet()).size)
        file.writeText("abîmé")
        assertEquals(2, other.around(track, 1_000, categories.toSet()).size)
        serve(content.replace("Café du Port", "Café du Pont"))
        other.download()
        assertEquals("Café du Pont", other.around(track, 1_000, categories.toSet()).last().poi.title)
    }

    @Test
    fun `une ligne abîmée fait échouer le téléchargement`() = runTest {
        for (line in listOf("0\t1\t2\t\t", "0\t1", "0\t1x\t2\t\t\t", "0\t\t2\t\t\t", "9\t1\t2\t\t\t", "")) {
            serve("bifurk-poi\t1\t2026-12-25\t1\twater\n$line\n")
            assertDownloadFails()
        }
        assertNull(store.age())
    }

    @Test
    fun `les catégories livrées sont lisibles, avec un symbole pour l'export`() {
        assertTrue(categories.all { it.gpxType != null && it.gpxSymbol != null })
        assertEquals(listOf("water", "restaurant", "bakery", "cafe", "toilets", "campsite"), categories.map { it.id })
    }
}
