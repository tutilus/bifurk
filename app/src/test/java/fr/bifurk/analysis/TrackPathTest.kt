package fr.bifurk.analysis

import fr.bifurk.model.LatLon
import fr.bifurk.model.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackPathTest {
    /** 200 m vers le nord, puis 100 m vers l'est ; le deuxième point est doublé. */
    private val m = Math.toDegrees(1 / 6_371_008.8)
    private val path = TrackPath(listOf(TrackPoint(0.0, 0.0, null), TrackPoint(200 * m, 0.0, null), TrackPoint(200 * m, 0.0, null), TrackPoint(200 * m, 100 * m, null)))

    private fun assertAt(north: Double, east: Double, p: LatLon?) {
        assertEquals(north, p!!.lat / m, 0.01)
        assertEquals(east, p.lon / m, 0.01)
    }

    @Test
    fun `position à une distance, bornée aux extrémités`() {
        assertEquals(300.0, path.lengthM, 0.01)
        assertAt(50.0, 0.0, path.positionAt(50.0))
        assertAt(200.0, 0.0, path.positionAt(200.0))
        assertAt(200.0, 60.0, path.positionAt(260.0))
        assertAt(0.0, 0.0, path.positionAt(-5.0))
        assertAt(200.0, 100.0, path.positionAt(999.0))
    }

    @Test
    fun `point du tracé le plus proche d'un appui`() {
        assertEquals(120.0, path.nearest(LatLon(120 * m, -30 * m))!!, 0.01)
        assertEquals(270.0, path.nearest(LatLon(215 * m, 70 * m))!!, 0.01)
        assertEquals(300.0, path.nearest(LatLon(200 * m, 500 * m))!!, 0.01)
        assertEquals(0.0, path.nearest(LatLon(-10 * m, 0.0))!!, 0.01)
    }

    @Test
    fun `portion entre deux distances, avec les points intermédiaires`() {
        val slice = path.slice(150.0, 250.0)
        assertAt(150.0, 0.0, slice.first())
        assertAt(200.0, 50.0, slice.last())
        assertEquals(4, slice.size)
        assertEquals(2, path.slice(10.0, 20.0).size)
        assertEquals(path.positions, path.slice(0.0, path.lengthM))
    }

    @Test
    fun `distance des étapes, dans l'ordre même sur un aller-retour`() {
        fun north(d: Int) = TrackPoint(d * m, 0.0, null)
        // 0 → 200 m → 0 → 100 m, sur la même route.
        val back = TrackPath(listOf(0, 50, 100, 150, 200, 150, 100, 50, 0, 50, 100).map(::north))
        fun distances(vararg stops: Int) = back.distancesOf(stops.map { LatLon(it * m, 5 * m) }).map { Math.round(it).toInt() }
        assertEquals(listOf(0, 500), distances(0, 100))
        assertEquals(listOf(0, 200, 400, 500), distances(0, 200, 0, 100))
        assertEquals("deux passages au même endroit", listOf(0, 100, 200, 300, 500), distances(0, 100, 200, 100, 100))
    }

    @Test
    fun `tracé vide`() {
        val empty = TrackPath(emptyList())
        assertNull(empty.positionAt(0.0))
        assertNull(empty.nearest(LatLon(0.0, 0.0)))
        assertEquals(emptyList<LatLon>(), empty.slice(0.0, 10.0))
    }
}
