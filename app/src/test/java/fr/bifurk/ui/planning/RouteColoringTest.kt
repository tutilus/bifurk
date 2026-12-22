package fr.bifurk.ui.planning

import fr.bifurk.model.ClassifiedSpan
import fr.bifurk.model.RouteClassification
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.SafetyClass
import fr.bifurk.model.WayType
import fr.bifurk.model.TrackPoint
import fr.bifurk.ui.theme.LightBifurkColors
import org.junit.Assert.assertEquals
import org.junit.Test

class RouteColoringTest {
    private val c = LightBifurkColors
    private val track = RoutedTrack((0..6).map { TrackPoint(48.0 + it * 0.001, 2.0, null) }, emptyList(), 1000)
    private val classes = RouteClassification(
        listOf(
            ClassifiedSpan(0, 1, 100, SafetyClass.CYCLING, WayType.TRACK),
            ClassifiedSpan(1, 3, 300, SafetyClass.CYCLING, WayType.ROAD),
            ClassifiedSpan(3, 4, 400, SafetyClass.QUIET, WayType.ROAD),
            ClassifiedSpan(4, 6, 200, SafetyClass.CYCLING, WayType.TRACK),
        ),
        safeRatio = 0.6,
    )

    @Test
    fun `portions voisines de même couleur réunies, sans trou entre les couleurs`() {
        val lines = RouteColoring.SAFETY.lines(track, classes, c)
        assertEquals(listOf(c.safetyCyclable, c.safetyCalme, c.safetyCyclable), lines.map { it.color })
        assertEquals(listOf(4, 2, 3), lines.map { it.points.size })
        lines.zipWithNext { a, b -> assertEquals(a.points.last(), b.points.first()) }
    }

    @Test
    fun `le type de voie donne un autre découpage`() {
        val lines = RouteColoring.WAY_TYPE.lines(track, classes, c)
        assertEquals(listOf(c.typePiste, c.typeRoute, c.typePiste), lines.map { it.color })
    }

    @Test
    fun `répartition dans l'ordre de la charte, sans les catégories absentes`() {
        val cycling = RouteColoring.SAFETY.shares(classes, c)
        assertEquals(listOf("Voies cyclables", "Faible circulation"), cycling.map { it.label })
        assertEquals(listOf(0.6, 0.4), cycling.map { it.ratio })
        assertEquals(listOf("Piste cyclable", "Route"), RouteColoring.WAY_TYPE.shares(classes, c).map { it.label })
    }

    @Test
    fun `sans classification, le tracé reste visible`() {
        val line = RouteColoring.SAFETY.lines(track, RouteClassification(emptyList(), null), c).single()
        assertEquals(7, line.points.size)
    }
}
