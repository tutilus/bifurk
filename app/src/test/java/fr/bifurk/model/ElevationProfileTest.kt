package fr.bifurk.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ElevationProfileTest {
    /** 500 m à 6 %, puis 500 m à −4 %. */
    private val profile = ElevationProfile(10.0, List(101) { if (it <= 50) it * 0.6 else 30 - (it - 50) * 0.4 }, 30, 20)

    @Test
    fun `pente de chaque pas, extrémités comprises`() {
        assertEquals(100, profile.grades.size)
        assertEquals(6.0, profile.gradeAt(0.0), 1e-6)
        assertEquals(6.0, profile.gradeAt(300.0), 1e-6)
        assertEquals(-4.0, profile.gradeAt(1_000.0), 1e-6)
        assertTrue("le sommet est lissé", profile.gradeAt(500.0) in -4.0..6.0)
    }

    @Test
    fun `altitude interpolée, bornée aux extrémités`() {
        assertEquals(1_000.0, profile.lengthM, 1e-6)
        assertEquals(0.9, profile.elevationAt(15.0), 1e-6)
        assertEquals(0.0, profile.elevationAt(-1.0), 1e-6)
        assertEquals(10.0, profile.elevationAt(2_000.0), 1e-6)
    }

    @Test
    fun `profil très court, sans pente aberrante`() {
        assertEquals(listOf(5.0), ElevationProfile(4.0, listOf(10.0, 10.2), 0, 0).grades.map { Math.round(it * 1e6) / 1e6 })
    }

    @Test
    fun `tranches de 3 pour cent, descentes dans la première`() {
        val expected = mapOf(-8.0 to 0, 2.4 to 0, 3.0 to 1, 5.4 to 1, 6.0 to 2, 9.0 to 3, 11.4 to 3, 12.0 to 4, 25.0 to 4)
        assertEquals(expected, expected.mapValues { (grade, _) -> SlopeClass.of(grade).ordinal })
    }
}
