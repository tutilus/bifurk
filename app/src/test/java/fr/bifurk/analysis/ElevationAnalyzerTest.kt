package fr.bifurk.analysis

import fr.bifurk.model.TrackPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ElevationAnalyzerTest {
    private val analyzer = ElevationAnalyzer()

    /** Tracé plein nord, un point tous les [spacing] mètres, altitude en fonction de la distance. */
    private fun track(length: Int, spacing: Int = 20, ele: (Double) -> Double?) = (0..length step spacing).map { d ->
        TrackPoint(48.0 + Math.toDegrees(d / 6_371_008.8), 2.0, ele(d.toDouble()))
    }

    @Test
    fun `plat bruité, aucun dénivelé`() {
        val random = Random(1)
        val p = analyzer.analyze(track(10_000) { 100 + random.nextDouble(-1.5, 1.5) })!!
        assertEquals(0, p.ascentM)
        assertEquals(0, p.descentM)
    }

    @Test
    fun `montée régulière`() {
        val p = analyzer.analyze(track(2_000) { it * 0.05 })!!
        assertEquals(100, p.ascentM)
        assertEquals(0, p.descentM)
        assertEquals(0.0, p.elevations.first(), 1e-6)
        assertEquals(100.0, p.elevations.last(), 1e-6)
        assertEquals(2_000.0, p.stepM * (p.elevations.size - 1), 0.01)
    }

    @Test
    fun `montée bruitée, le bruit ne s'ajoute pas`() {
        val random = Random(2)
        val p = analyzer.analyze(track(4_000) { it * 0.03 + random.nextDouble(-1.5, 1.5) })!!
        assertEquals(120.0, p.ascentM.toDouble(), 3.0)
        assertEquals(0, p.descentM)
    }

    @Test
    fun `dents de scie, chaque bosse compte dans les deux sens`() {
        // Cinq bosses de 20 m, 500 m de montée puis 500 m de descente.
        val p = analyzer.analyze(track(5_000) { d -> (d % 1000).let { if (it <= 500) it else 1000 - it } * 0.04 })!!
        // Le lissage arrondit un peu les sommets et les creux.
        assertEquals(100.0, p.ascentM.toDouble(), 5.0)
        assertEquals(p.ascentM.toDouble(), p.descentM.toDouble(), 1.0)
    }

    @Test
    fun `les bosses sous le seuil sont ignorées`() {
        val p = analyzer.analyze(track(4_000) { d -> (d % 400).let { if (it <= 200) it else 400 - it } * 0.01 })!!
        assertEquals(0, p.ascentM + p.descentM)
    }

    @Test
    fun `montée moins descente donne l'écart entre départ et arrivée`() {
        val p = analyzer.analyze(track(3_000) { d -> if (d < 2_000) 50 + d * 0.04 else 130 - (d - 2_000) * 0.06 })!!
        assertEquals(70.0 - 50.0, (p.ascentM - p.descentM).toDouble(), 1.5)
    }

    @Test
    fun `altitudes manquantes interpolées, tracé sans altitude signalé`() {
        val p = analyzer.analyze(track(2_000) { if (it in 500.0..900.0) null else it * 0.05 })!!
        assertEquals(100, p.ascentM)
        assertNull(analyzer.analyze(track(2_000) { null }))
        assertNull(analyzer.analyze(emptyList()))
        val still = TrackPoint(48.0, 2.0, 10.0)
        assertNull(analyzer.analyze(listOf(still, still)))
    }

    @Test
    fun `points confondus acceptés`() {
        val points = track(1_000) { it * 0.05 }.flatMap { listOf(it, it) }
        val p = analyzer.analyze(points)!!
        assertEquals(50, p.ascentM)
        assertTrue(p.elevations.all { it.isFinite() })
    }
}
