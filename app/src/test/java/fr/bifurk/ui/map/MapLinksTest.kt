package fr.bifurk.ui.map

import fr.bifurk.model.LatLon
import org.junit.Assert.assertEquals
import org.junit.Test

class MapLinksTest {
    private val positions = (0..3).map { LatLon(48.0, 2.0 + it) }
    private val markers = positions.mapIndexed { i, p -> MapMarker(10L + i, p, MarkerKind.STEP) }

    @Test
    fun `le point déplacé est relié au précédent et au suivant`() {
        assertEquals(positions.subList(0, 3), linksOf(markers, 11))
        assertEquals("départ : seulement le suivant", positions.take(2), linksOf(markers, 10))
        assertEquals("arrivée : seulement le précédent", positions.takeLast(2), linksOf(markers, 13))
        assertEquals(emptyList<LatLon>(), linksOf(markers, 99))
    }
}
