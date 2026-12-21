package fr.bifurk.data.routing

import fr.bifurk.data.net.NetworkModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lecture d'une vraie réponse de brouter-server 1.7.11 (trajet de 1,6 km près de la gare de Lyon). */
class BRouterGeoJsonTest {
    private val json = NetworkModule.provideJson()
    private val body = javaClass.getResource("/brouter/gare-de-lyon-court.geojson")!!.readText()
    private val track = BRouterGeoJson.parse(json, body)

    @Test
    fun `points, altitudes et totaux`() {
        assertEquals(123, track.points.size)
        assertTrue(track.points.all { it.ele != null })
        assertEquals(1654, track.lengthM)
        assertEquals(269, track.durationS)
        assertEquals(1, track.ascentM)
    }

    @Test
    fun `chaque message devient une portion, et elles couvrent tout le tracé sans trou`() {
        assertEquals(69, track.ways.size)
        assertEquals(0, track.ways.first().start)
        assertEquals(track.points.lastIndex, track.ways.last().end)
        track.ways.zipWithNext { a, b -> assertEquals(a.end, b.start) }
        assertTrue(track.ways.all { it.end > it.start })
    }

    @Test
    fun `les longueurs des portions font la longueur totale`() {
        assertEquals(track.lengthM, track.ways.sumOf { it.lengthM })
    }

    @Test
    fun `tags OSM lus, sens de parcours séparé des tags`() {
        assertTrue(track.ways.any { it.tags["highway"] == "cycleway" })
        assertTrue(track.ways.any { it.reversed })
        assertFalse(track.ways.any { "reversedirection" in it.tags })
    }

    @Test
    fun `lecture des tags`() {
        assertEquals(
            mapOf("highway" to "cycleway", "surface" to "asphalt", "name" to "x=y"),
            BRouterGeoJson.parseTags("highway=cycleway  surface=asphalt name=x=y sans-egal"),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `réponse sans tracé`() {
        BRouterGeoJson.parse(json, """{"type":"FeatureCollection","features":[]}""")
    }
}
