package fr.bifurk.analysis

import fr.bifurk.model.TrackPoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteSimilarityTest {
    /** Ligne d'ouest en est de [km] km, décalée de [offsetM] mètres vers le nord entre deux bornes (km). */
    private fun line(km: Int, spacingM: Int, offsetM: Double = 0.0, from: Double = 0.0, to: Double = 1e9) =
        (0..km * 1000 step spacingM).map { d ->
            val shifted = d / 1000.0 in from..to
            TrackPoint(47.0 + (if (shifted) offsetM else 0.0) / 111_195.0, 3.0 + d / (111_195.0 * 0.682), null)
        }

    @Test
    fun `route parallèle toute proche, même avec des points différents`() {
        assertTrue(RouteSimilarity.nearlySame(line(15, 500), line(15, 70, offsetM = 26.0, from = 5.0, to = 8.0)))
    }

    @Test
    fun `détour ou trajet plus long, routes différentes`() {
        assertFalse(RouteSimilarity.nearlySame(line(15, 100), line(15, 100, offsetM = 300.0, from = 5.0, to = 8.0)))
        assertFalse("l'un contient l'autre", RouteSimilarity.nearlySame(line(10, 100), line(15, 100)))
        assertFalse(RouteSimilarity.nearlySame(line(10, 100), emptyList()))
    }
}
