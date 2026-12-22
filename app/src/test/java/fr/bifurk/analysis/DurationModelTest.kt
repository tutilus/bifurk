package fr.bifurk.analysis

import fr.bifurk.model.ElevationProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DurationModelTest {
    private val speeds = BikeSpeeds(
        flatKmh = 18.0, minKmh = 6.0, maxKmh = 27.0,
        gradeFactors = listOf(GradeFactor(-5.0, 2.0), GradeFactor(0.0, 1.0), GradeFactor(5.0, 0.5), GradeFactor(10.0, 0.1)),
    )

    private fun slope(percent: Double) = ElevationProfile(10.0, List(101) { it * percent / 10 }, 0, 0)

    @Test
    fun `vitesse interpolée et bornée`() {
        assertEquals(18.0, speeds.speedKmh(0.0), 1e-9)
        assertEquals(9.0, speeds.speedKmh(5.0), 1e-9)
        assertEquals(13.5, speeds.speedKmh(2.5), 1e-9)
        assertEquals("vitesse minimale", 6.0, speeds.speedKmh(9.0), 1e-9)
        assertEquals("au-delà de la table", 6.0, speeds.speedKmh(30.0), 1e-9)
        assertEquals("vitesse maximale", 27.0, speeds.speedKmh(-20.0), 1e-9)
    }

    @Test
    fun `durée selon la pente`() {
        assertEquals(200, DurationModel.estimate(1000, slope(0.0), speeds))
        assertEquals(400, DurationModel.estimate(1000, slope(5.0), speeds))
        assertEquals("sans altitude, comme sur le plat", 200, DurationModel.estimate(1000, null, speeds))
    }

    @Test
    fun `un aller-retour en côte prend plus de temps que le même trajet à plat`() {
        val hill = DurationModel.estimate(1000, slope(4.0), speeds) + DurationModel.estimate(1000, slope(-4.0), speeds)
        assertTrue(hill > 400)
    }

    @Test
    fun `réglages incohérents refusés`() {
        assertThrows(IllegalArgumentException::class.java) { speeds.copy(minKmh = 20.0) }
        assertThrows(IllegalArgumentException::class.java) { speeds.copy(gradeFactors = emptyList()) }
        assertThrows(IllegalArgumentException::class.java) { speeds.copy(gradeFactors = speeds.gradeFactors.reversed()) }
    }
}
