package fr.bifurk.gpx

import fr.bifurk.data.net.NetworkModule
import fr.bifurk.data.routing.BRouterGeoJson
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.Poi
import fr.bifurk.model.PoiCategory
import fr.bifurk.model.TrackPoint
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.SAXException
import java.time.Instant
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.stream.StreamSource
import javax.xml.validation.SchemaFactory

class GpxWriterTest {
    private val locale = Locale.getDefault()
    private val time = Instant.parse("2026-12-23T18:42:07.123Z")
    private val points = listOf(TrackPoint(48.8443, 2.3733, 35.25), TrackPoint(48.85, 2.3, null), TrackPoint(48.8449, 2.2193, -1.0))
    private val places = listOf(
        Place("Gare de Lyon", "75012 Paris", LatLon(48.8443, 2.3733)),
        Place("Point 48.8500, 2.3000", "", LatLon(48.85, 2.3)),
        Place("Saint-Cloud", "92210", LatLon(48.8449, 2.2193)),
    )

    private fun validate(gpx: String) {
        val schema = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
            .newSchema(StreamSource(javaClass.getResourceAsStream("/gpx/gpx-1.1.xsd")))
        schema.newValidator().validate(StreamSource(gpx.reader()))
    }

    private fun parse(gpx: String): Document =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(gpx.byteInputStream())

    private fun Document.all(tag: String) = getElementsByTagName(tag).let { n -> List(n.length) { n.item(it) as Element } }

    @After
    fun restoreLocale() = Locale.setDefault(locale)

    @Test
    fun `toutes les options donnent un fichier conforme au schéma GPX 1_1`() {
        for (format in GpxFormat.entries) for (stops in listOf(true, false)) for (max in listOf(null, 2)) {
            validate(GpxWriter.write("Trajet", points, places, GpxOptions(format, stops, max), time))
        }
    }

    @Test
    fun `le schéma refuse bien un fichier incorrect`() {
        val gpx = GpxWriter.write("Trajet", points, places, time = time)
        assertThrows(SAXException::class.java) { validate(gpx.replace("lat=\"48.844300\"", "lat=\"148\"")) }
    }

    @Test
    fun `la trace garde les points, les altitudes et les étapes`() {
        val doc = parse(GpxWriter.write("Trajet", points, places, time = time))
        val track = doc.all("trkpt")
        assertEquals(points.map { it.lat to it.lon }, track.map { it.getAttribute("lat").toDouble() to it.getAttribute("lon").toDouble() })
        assertEquals("un point sans altitude n'en reçoit pas", 2, doc.all("ele").size)
        assertEquals(-1.0, track.last().textContent.toDouble(), 0.0)
        assertEquals(3, doc.all("wpt").size)
        assertEquals("Gare de Lyon", doc.all("wpt").first().getElementsByTagName("name").item(0).textContent)
        assertEquals("l'étape seule a une catégorie", listOf(1), doc.all("wpt").indices.filter { doc.all("wpt")[it].getElementsByTagName("type").length > 0 })
        assertEquals("2026-12-23T18:42:07Z", doc.all("time").single().textContent)
    }

    @Test
    fun `l'itinéraire remplace la trace, les étapes sont facultatives`() {
        val doc = parse(GpxWriter.write("Trajet", points, places, GpxOptions(GpxFormat.ROUTE, stops = false), time))
        assertEquals(3, doc.all("rtept").size)
        assertEquals(0, doc.all("trk").size + doc.all("wpt").size)
    }

    @Test
    fun `les points d'intérêt suivent les étapes, avec leur catégorie et leur symbole`() {
        val water = PoiCategory("water", "Points d'eau", "Point d'eau", "Water", "Drinking Water")
        val pois = listOf(
            Poi(water, LatLon(48.85, 2.31), uncertain = true),
            Poi(PoiCategory("cafe", "Cafés", "Café", "Cafe", "Restaurant"), LatLon(48.85, 2.29), "Chez <Zoé>", "Mo-Fr 08:00-18:00"),
        )
        for (format in GpxFormat.entries) for (stops in listOf(true, false)) {
            val gpx = GpxWriter.write("Trajet", points, places, GpxOptions(format, stops), time, pois)
            validate(gpx)
            val found = parse(gpx).all("wpt").takeLast(2).map { w ->
                listOf("name", "desc", "sym", "type").map { w.getElementsByTagName(it).item(0)?.textContent }
            }
            assertEquals(
                listOf(
                    listOf("Point d'eau (à vérifier)", "Potabilité non indiquée", null, "Point d'eau"),
                    listOf("Chez <Zoé>", "Mo-Fr 08:00-18:00", "Restaurant", "Cafe"),
                ),
                found,
            )
        }
    }

    @Test
    fun `les caractères spéciaux sont échappés, les caractères interdits retirés`() {
        val gpx = GpxWriter.write("L'été <à> \"vélo\" & 🚲\u0000\u000B", points, places, time = time)
        validate(gpx)
        assertEquals("L'été <à> \"vélo\" & 🚲", parse(gpx).all("name").first().textContent)
    }

    @Test
    fun `les nombres ne dépendent pas de la langue du téléphone`() {
        for (tag in listOf("fr", "ar-EG", "fa")) {
            Locale.setDefault(Locale.forLanguageTag(tag))
            validate(GpxWriter.write("Trajet", points, places, time = time))
        }
    }

    @Test
    fun `un vrai tracé BRouter donne un fichier conforme`() {
        val json = javaClass.getResource("/brouter/gare-de-lyon-court.geojson")!!.readText()
        val track = BRouterGeoJson.parse(NetworkModule.provideJson(), json).points
        val gpx = GpxWriter.write("Trajet", track, places, time = time)
        validate(gpx)
        assertEquals(track.size, parse(gpx).all("trkpt").size)
    }

    @Test
    fun `le nom du fichier perd les caractères refusés`() {
        assertEquals("Paris Lyon – Courte.gpx", gpxFileName("Paris / Lyon – Courte"))
        assertEquals("Trajet.gpx", gpxFileName(" ../:? "))
        assertTrue(gpxFileName("é".repeat(300)).toByteArray().size < 255)
    }
}
