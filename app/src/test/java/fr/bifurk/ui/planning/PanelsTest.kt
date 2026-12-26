package fr.bifurk.ui.planning

import fr.bifurk.analysis.DryStretch
import fr.bifurk.model.Journey
import fr.bifurk.model.Trip
import fr.bifurk.model.TripSummary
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
    fun `alerte sur l'eau, en kilomètres ronds`() = assertEquals(
        "Pas d'eau potable signalée sur 32\u00A0km, du km\u00A018 au km\u00A050",
        dryStretchText(DryStretch(18_100.0, 50_300.0)),
    )

    @Test
    fun `résumé d'un voyage, sans cacher ce qui manque`() {
        fun trip(summary: TripSummary?) = Trip(1, "A", emptyList(), "VAE", summary)
        fun text(vararg trips: Trip) = describe(Journey(1, "Loire", false, trips.toList())).replace('\u00A0', ' ')
        val day = trip(TripSummary("SAFE", 60_000, 14_400, 500))
        assertEquals("Aucun trajet", text())
        assertEquals("1 trajet · pas encore calculé", text(trip(null)))
        assertEquals("2 trajets · 8 h 00 · 120 km · D+ 1000 m", text(day, day))
        assertEquals("2 trajets · 4 h 00 · 60,0 km · D+ 500 m · sans compter 1 non calculé", text(day, trip(null)))
    }

    @Test
    fun `colonne réduite, points du milieu abrégés au-delà de cinq`() {
        assertEquals(listOf(0, 1), railMarks(2))
        assertEquals(listOf(0, 1, 2, 3, 4), railMarks(5))
        assertEquals(listOf(0, 1, null, 8, 9), railMarks(10))
    }
}
