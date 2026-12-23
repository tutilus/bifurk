package fr.bifurk.ui.planning

import org.junit.Assert.assertEquals
import org.junit.Test

class PanelsTest {
    @Test
    fun `titre du trajet, du plus complet au plus court`() {
        assertEquals(
            listOf("Decize → Moulins → Bourbon-Lancy", "Decize → … → Bourbon-Lancy"),
            tripTitles(listOf("Decize", "Moulins", "Bourbon-Lancy")),
        )
        assertEquals("sans étape, rien à abréger", listOf("Decize → Moulins"), tripTitles(listOf("Decize", "Moulins")))
    }

    @Test
    fun `colonne réduite, points du milieu abrégés au-delà de cinq`() {
        assertEquals(listOf(0, 1), railMarks(2))
        assertEquals(listOf(0, 1, 2, 3, 4), railMarks(5))
        assertEquals(listOf(0, 1, null, 8, 9), railMarks(10))
    }
}
