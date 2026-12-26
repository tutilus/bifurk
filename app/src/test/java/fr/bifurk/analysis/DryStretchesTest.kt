package fr.bifurk.analysis

import org.junit.Assert.assertEquals
import org.junit.Test

class DryStretchesTest {
    @Test
    fun `les portions trop longues, départ et arrivée compris`() = assertEquals(
        listOf(DryStretch(0.0, 30_000.0), DryStretch(45_000.0, 80_000.0)),
        dryStretches(listOf(45_000.0, 30_000.0, 31_000.0), 80_000.0, 30_000.0),
    )

    @Test
    fun `aucun point d'eau, tout le trajet`() {
        assertEquals(listOf(DryStretch(0.0, 40_000.0)), dryStretches(emptyList(), 40_000.0, 30_000.0))
        assertEquals(emptyList<DryStretch>(), dryStretches(emptyList(), 20_000.0, 30_000.0))
    }
}
