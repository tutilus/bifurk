package fr.bifurk.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapScaleTest {
    @Test
    fun `longueur ronde la plus grande qui tient`() {
        assertEquals(MapScale(50, 50f), mapScale(metersPerDp = 1.0, maxWidthDp = 96f))
        assertEquals(MapScale(100, 100f), mapScale(1.0, 100f))
        assertEquals(MapScale(2_000, 80f), mapScale(25.0, 96f))
        assertEquals(5_000, mapScale(60.0, 96f)!!.meters)
    }

    @Test
    fun `la barre reste lisible à tous les zooms`() {
        generateSequence(0.05) { it * 1.3 }.takeWhile { it < 20_000 }.forEach {
            val width = mapScale(it, 96f)!!.widthDp
            assertTrue("$it m/dp : $width dp", width in 38f..96.01f)
        }
    }

    @Test
    fun `échelle inconnue`() {
        assertNull(mapScale(0.0, 96f))
        assertNull(mapScale(Double.NaN, 96f))
    }
}
