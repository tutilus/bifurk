package fr.bifurk.ui.planning

import fr.bifurk.analysis.TrackPath
import fr.bifurk.model.ClassifiedSpan
import fr.bifurk.model.ElevationProfile
import fr.bifurk.model.RouteClassification
import fr.bifurk.model.RouteStats
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.SafetyClass
import fr.bifurk.model.WayType
import fr.bifurk.model.TrackPoint
import fr.bifurk.ui.theme.LightBifurkColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    private val path = TrackPath(track.points)
    private fun stats(classes: RouteClassification, elevation: ElevationProfile? = null) = RouteStats(1000, 200, elevation, classes)
    private fun RouteColoring.lines(classes: RouteClassification) = sections(path, stats(classes), c).lines(path)

    @Test
    fun `portions voisines de même couleur réunies, sans trou entre les couleurs`() {
        val lines = RouteColoring.SAFETY.lines(classes)
        assertEquals(listOf(c.safetyCyclable, c.safetyCalme, c.safetyCyclable), lines.map { it.color })
        assertEquals(listOf(4, 2, 3), lines.map { it.points.size })
        lines.zipWithNext { a, b -> assertEquals(a.points.last(), b.points.first()) }
    }

    @Test
    fun `le type de voie donne un autre découpage`() {
        val lines = RouteColoring.WAY_TYPE.lines(classes)
        assertEquals(listOf(c.typePiste, c.typeRoute, c.typePiste), lines.map { it.color })
    }

    @Test
    fun `répartition dans l'ordre de la charte, sans les catégories absentes`() {
        val cycling = RouteColoring.SAFETY.shares(stats(classes), c)
        assertEquals(listOf("Voies cyclables", "Faible circulation"), cycling.map { it.label })
        assertEquals(listOf(0.6, 0.4), cycling.map { it.ratio })
        assertEquals(listOf("Piste cyclable", "Route"), RouteColoring.WAY_TYPE.shares(stats(classes), c).map { it.label })
    }

    @Test
    fun `sans classification, le tracé reste visible`() {
        val line = RouteColoring.SAFETY.lines(RouteClassification(emptyList(), null)).single()
        assertEquals(7, line.points.size)
    }

    @Test
    fun `la pente découpe le tracé entre ses points, du départ à l'arrivée`() {
        // Plat sur la première moitié, 5 % sur la seconde.
        val step = path.lengthM / 60
        val elevation = ElevationProfile(step, List(61) { (it - 30).coerceAtLeast(0) * step * 0.05 }, 17, 0)
        val stats = stats(classes, elevation)
        val sections = RouteColoring.SLOPE.sections(path, stats, c)
        assertEquals(listOf(c.slope[0], c.slope[1]), sections.map { it.color })
        assertEquals(path.lengthM / 2, sections[0].toM, 50.0)
        val lines = sections.lines(path)
        assertEquals(path.positions.first(), lines.first().points.first())
        assertEquals(path.positions.last().lat, lines.last().points.last().lat, 1e-9)
        assertEquals(lines[0].points.last(), lines[1].points.first())
        assertEquals(1.0, RouteColoring.SLOPE.shares(stats, c).sumOf { it.ratio }, 1e-9)
    }

    @Test
    fun `sans altitude, la pente laisse un tracé neutre et aucune répartition`() {
        assertEquals(c.routeInactive, RouteColoring.SLOPE.lines(classes).single().color)
        assertEquals(emptyList<CategoryShare>(), RouteColoring.SLOPE.shares(stats(classes), c))
    }

    @Test
    fun `un trajet plat garde une échelle verticale d'au moins 50 m`() {
        val scale = ElevationScale.of(ElevationProfile(10.0, listOf(30.0, 32.0, 31.0), 0, 0))
        assertTrue(scale.maxM - scale.minM >= 50)
        assertTrue(scale.fraction(30.0) > 0f && scale.fraction(32.0) < 0.3f)
    }
}
