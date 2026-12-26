package fr.bifurk.analysis

import fr.bifurk.model.LatLon
import fr.bifurk.model.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CorridorTest {
    // Environ 7,3 km vers l'est à 49° N, puis 11,1 km vers le nord.
    private val track = listOf(TrackPoint(49.0, 2.0, null), TrackPoint(49.0, 2.1, null), TrackPoint(49.1, 2.1, null))

    @Test
    fun `un point proche a sa distance au tracé et depuis le départ`() {
        val hit = Corridor(track, 1_000.0).locate(LatLon(49.0045, 2.05))!!
        assertEquals(500.0, hit.gapM, 5.0)
        assertEquals(3_648.0, hit.distanceM, 10.0)
    }

    @Test
    fun `la limite est respectée dans toutes les directions`() {
        val corridor = Corridor(track, 1_000.0)
        assertNotNull(corridor.locate(LatLon(49.0089, 2.05)))
        assertNull(corridor.locate(LatLon(49.0092, 2.05)))
        // À l'est du segment nord-sud : un degré de longitude vaut ici 73 km.
        assertNotNull(corridor.locate(LatLon(49.05, 2.1135)))
        assertNull(corridor.locate(LatLon(49.05, 2.1140)))
        assertNull(corridor.locate(LatLon(48.0, 2.0)))
    }

    @Test
    fun `même résultat qu'en parcourant tout le tracé`() {
        val random = java.util.Random(1)
        val points = generateSequence(TrackPoint(46.8, 3.4, null)) {
            TrackPoint(it.lat + random.nextGaussian() * 0.002, it.lon + random.nextGaussian() * 0.003, null)
        }.take(400).toList()
        val narrow = Corridor(points, 300.0)
        // Une case unique, ou presque : tous les segments sont examinés.
        val wide = Corridor(points, 500_000.0)
        repeat(2_000) {
            val p = points[random.nextInt(points.size)]
            val position = LatLon(p.lat + random.nextGaussian() * 0.004, p.lon + random.nextGaussian() * 0.005)
            val expected = wide.locate(position)!!.gapM
            val hit = narrow.locate(position)
            if (expected <= 300.0) assertEquals(expected, hit!!.gapM, 1e-6) else assertNull(hit)
            if (hit != null) assertTrue(narrow.mayContain(position.lat, position.lon))
        }
    }

    @Test
    fun `un aller-retour passe deux fois devant le même point`() {
        val out = (0..100).map { TrackPoint(49.0, 2.0 + it * 0.002, null) }
        val corridor = Corridor(out + out.reversed().drop(1), 500.0)
        val total = 2 * 0.2 * 72_950.0
        val passes = corridor.passes(LatLon(49.002, 2.05)).map { it.distanceM }
        assertEquals(2, passes.size)
        assertEquals(total / 8, passes[0], 30.0)
        assertEquals(total * 7 / 8, passes[1], 30.0)
        assertEquals("demi-tour : un seul passage", 1, corridor.passes(LatLon(49.002, 2.2)).size)
        assertTrue(corridor.passes(LatLon(49.01, 2.05)).isEmpty())
    }

    @Test
    fun `un tracé vide ne contient rien`() {
        val empty = Corridor(emptyList(), 1_000.0)
        assertNull(empty.locate(LatLon(49.0, 2.0)))
        assertFalse(empty.mayContain(49.0, 2.0))
    }
}
