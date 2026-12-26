package fr.bifurk.gpx

import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GpxReaderTest {
    private fun read(text: String) = GpxReader.read(text.byteInputStream())
    private fun refused(text: String) = assertThrows(GpxException::class.java) { read(text) }.message!!

    @Test
    fun `un fichier exporté par Bifurk se relit à l'identique, trace ou itinéraire`() {
        val points = listOf(TrackPoint(48.8443, 2.3733, 35.3), TrackPoint(48.85, 2.3, null), TrackPoint(48.8449, 2.2193, -1.0))
        val places = listOf(Place("Gare <de> Lyon", "75012", LatLon(48.8443, 2.3733)), Place("Saint-Cloud", "", LatLon(48.8449, 2.2193)))
        for (format in GpxFormat.entries) {
            val gpx = read(GpxWriter.write("L'été & après", points, places, GpxOptions(format)))
            assertEquals(points, gpx.points)
            assertEquals("L'été & après", gpx.name)
            assertEquals(places.map { it.title to it.position }, gpx.waypoints)
            assertEquals(1, gpx.trackCount)
        }
    }

    @Test
    fun `sans espace de noms ou avec préfixe, segments réunis, points abîmés et répétés ignorés`() {
        val gpx = read(
            """<g:gpx xmlns:g="http://www.topografix.com/GPX/1/0" version="1.0"><g:trk>
                <g:trkseg><g:trkpt lat="48.0" lon="2.0"><g:ele>haut</g:ele><g:extensions><g:ele>9</g:ele></g:extensions></g:trkpt>
                <g:trkpt lat="48.0" lon="2.0"/><g:trkpt lat="91" lon="2"/><g:trkpt lat="NaN" lon="2"/><g:trkpt lon="2"/></g:trkseg>
                <g:trkseg><g:trkpt lat=" 48.1 " lon="2.0"><g:ele> 12.5 </g:ele></g:trkpt></g:trkseg></g:trk></g:gpx>""",
        )
        assertEquals(listOf(TrackPoint(48.0, 2.0, null), TrackPoint(48.1, 2.0, 12.5)), gpx.points)
        assertNull(gpx.name)
        assertEquals(gpx.points, read("""<gpx><rte><rtept lat="48.0" lon="2.0"/><rtept lat="48.1" lon="2.0"><ele>12.5</ele></rtept></rte></gpx>""").points)
    }

    @Test
    fun `de plusieurs tracés, le premier qui n'est pas vide`() {
        fun trk(name: String, vararg lats: Double) =
            "<trk><name>$name</name><trkseg>${lats.joinToString("") { "<trkpt lat=\"$it\" lon=\"2\"/>" }}</trkseg></trk>"
        val gpx = read("<gpx><metadata><name>Tout</name></metadata>${trk("Vide")}${trk("Un", 48.0, 48.1)}${trk("Deux", 47.0, 47.1)}</gpx>")
        assertEquals("Un" to 2, gpx.name to gpx.trackCount)
        assertEquals(48.0, gpx.points.first().lat, 0.0)
    }

    @Test
    fun `les fichiers sans tracé, étrangers ou piégés sont refusés`() {
        assertTrue("aucun tracé" in refused("""<gpx><wpt lat="48" lon="2"><name>A</name></wpt></gpx>"""))
        assertTrue("pas un GPX" in refused("<kml/>"))
        for (text in listOf("", "bonjour", "<gpx><trk>", "\u0000\u0001")) assertTrue("pas un GPX" in refused(text))
        val points = """<trk><trkseg><trkpt lat="48" lon="2"/><trkpt lat="49" lon="2"/></trkseg></trk>"""
        refused("""<!DOCTYPE gpx [<!ENTITY x SYSTEM "file:///etc/passwd">]><gpx><name>&x;</name>$points</gpx>""")
        refused("""<!DOCTYPE gpx [<!ENTITY a "aaaa"><!ENTITY b "&a;&a;&a;">]><gpx><name>&b;</name>$points</gpx>""")
    }

    @Test
    fun `un très long enregistrement est allégé`() {
        val text = (0..30_000).joinToString("", "<gpx><trk><trkseg>", "</trkseg></trk></gpx>") {
            "<trkpt lat=\"${45 + it * 1e-5}\" lon=\"${2 + (it % 7) * 1e-5}\"/>"
        }
        assertEquals(GpxReader.MAX_POINTS, read(text).points.size)
    }
}
