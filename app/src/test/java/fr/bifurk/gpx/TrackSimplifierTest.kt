package fr.bifurk.gpx

import fr.bifurk.model.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sin

class TrackSimplifierTest {
    private fun track(vararg p: Pair<Double, Double>) = p.map { (lat, lon) -> TrackPoint(lat, lon, null) }

    @Test
    fun `un tracé assez court est rendu tel quel`() {
        val points = track(46.0 to 3.0, 46.1 to 3.1, 46.2 to 3.0)
        assertSame(points, TrackSimplifier.simplify(points, 3))
    }

    @Test
    fun `les virages sont gardés avant les points alignés`() {
        val points = track(46.0 to 3.0, 46.0 to 3.01, 46.0 to 3.02, 46.01 to 3.02, 46.02 to 3.02)
        assertEquals(listOf(points[0], points[2], points[4]), TrackSimplifier.simplify(points, 3))
    }

    @Test
    fun `un aller-retour garde son demi-tour`() {
        val points = track(46.0 to 3.0, 46.0 to 3.1, 46.0 to 3.2, 46.0 to 3.1, 46.0 to 3.0)
        assertEquals(listOf(points[0], points[2], points[4]), TrackSimplifier.simplify(points, 3))
    }

    @Test
    fun `la limite est atteinte, l'ordre et les extrémités sont conservés`() {
        val points = List(20_000) { TrackPoint(46 + sin(it / 50.0) / 100, 3 + it / 20_000.0, null) }
        val kept = TrackSimplifier.simplify(points, 2_000)
        assertEquals(2_000, kept.size)
        assertEquals(points.first(), kept.first())
        assertEquals(points.last(), kept.last())
        assertTrue(kept.zipWithNext().all { (a, b) -> a.lon < b.lon })
    }

    @Test
    fun `des points tous confondus ne posent pas de problème`() {
        assertEquals(4, TrackSimplifier.simplify(List(10) { TrackPoint(46.0, 3.0, null) }, 4).size)
    }
}
