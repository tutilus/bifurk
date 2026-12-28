package fr.bifurk.analysis

import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.StopKind
import fr.bifurk.model.TrackPoint
import fr.bifurk.model.Trip
import fr.bifurk.model.TripSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class StagePlannerTest {
    // Plein nord, un point par kilomètre environ : 120 km.
    private val kmLat = 1 / 111.195
    private fun at(km: Double) = LatLon(45 + km * kmLat, 2.0)
    private val points = (0..120).map { at(it.toDouble()).let { p -> TrackPoint(p.lat, p.lon, 100.0) } }
    private val path = TrackPath(points)
    private fun point(name: String, km: Double, night: Boolean = false) = JourneyPoint(Place(name, "", at(km)), night)
    private val ends = listOf(point("A", 0.0), point("B", 120.0))
    private fun plan(points: List<JourneyPoint>, km: Int) = StagePlanner.plan(points, path, km * 1000.0)
    private fun List<StagePlan>.km() = map { (it.toM / 1000).roundToInt() }

    @Test
    fun `étapes égales, jamais plus de 25 pour cent au-delà de la distance voulue`() {
        assertEquals(listOf(40, 80, 120), plan(ends, 45).km())
        assertEquals(listOf(120), plan(ends, 100).km())
        for (km in 10..200) assertTrue("$km", plan(ends, km).all { it.toM - it.fromM <= km * 1000 * 1.25 + 1 })
        val stages = plan(ends, 45)
        assertEquals(listOf("A", "Arrêt au km 40"), stages[0].places.map { it.title })
        assertEquals(listOf(StopKind.AUTO, StopKind.AUTO, StopKind.VIA), stages.map { it.arrival })
        assertTrue("chacune part d'où finit la précédente", stages.zipWithNext().all { (a, b) -> a.places.last() == b.places.first() })
    }

    @Test
    fun `un arrêt voulu est respecté, et chaque côté se découpe à part`() {
        val stages = plan(listOf(ends[0], point("Camping", 52.0, night = true), ends[1]), 45)
        assertEquals(listOf(52, 86, 120), stages.km())
        assertEquals("Camping" to StopKind.FIXED, stages[0].places.last().title to stages[0].arrival)
        assertEquals(1, stages[0].arrivalPoint)
        assertEquals("jamais d'étape vide", listOf(52, 120), plan(listOf(ends[0], point("C", 52.0, true), point("D", 52.0, true), ends[1]), 100).km())
        assertEquals("deux arrêts voulus voisins restent tous les deux", listOf(52, 53, 120), plan(listOf(ends[0], point("C", 52.0, true), point("D", 53.0, true), ends[1]), 100).km())
    }

    @Test
    fun `un lieu de passage proche attire l'arrêt, les autres restent dans leur étape`() {
        val stages = plan(listOf(ends[0], point("Ville", 38.0), point("Pont", 60.0), ends[1]), 45)
        assertEquals(listOf(38, 80, 120), stages.km())
        assertEquals(StopKind.VIA, stages[0].arrival)
        assertEquals(listOf(listOf("A", "Ville"), listOf("Ville", "Pont", "Arrêt au km 80"), listOf("Arrêt au km 80", "B")), stages.map { s -> s.places.map { it.title } })
    }

    private fun trip(places: List<Place>, arrival: StopKind, note: String = "", m: Int = 10_000) =
        Trip(1, "J", places, "V", TripSummary("S", m, 1, 1), note = note, arrival = arrival)

    @Test
    fun `recoller les étapes redonne les points choisis`() {
        val chosen = listOf(ends[0], point("Ville", 38.0), point("Camping", 60.0, night = true), ends[1])
        val trips = plan(chosen, 30).map { trip(it.places, it.arrival) }
        assertTrue(trips.size > 3)
        assertEquals(chosen, StagePlanner.points(trips))
        val gap = listOf(trip(listOf(ends[0].place, point("X", 10.0).place), StopKind.AUTO), trip(listOf(point("Y", 20.0).place, ends[1].place), StopKind.AUTO))
        assertEquals("sans chemin entre deux étapes, on repart de la seconde", listOf("A", "Y", "B"), StagePlanner.points(gap).map { it.place.title })
    }

    @Test
    fun `les remarques suivent leur endroit`() {
        val p = listOf(ends[0].place, ends[1].place)
        fun trips(vararg m: Pair<Int, String>) = m.map { trip(p, StopKind.AUTO, it.second, it.first) }
        val old = trips(40 to "a", 40 to "", 40 to "c")
        assertEquals(listOf("a", "c"), StagePlanner.carryNotes(old, trips(60 to "", 60 to "")).map { it.note })
        assertEquals("aucune ne se perd", listOf("a\nc"), StagePlanner.carryNotes(old, trips(120 to "")).map { it.note })
    }

    @Test
    fun `portion de tracé`() {
        val part = RoutedTrack(points, emptyList(), 120_000).slice(path, 10_500.0, 20_000.0)
        assertEquals(9_500, part.lengthM)
        assertEquals(at(10.5).lat, part.points.first().lat, 1e-4)
        assertEquals(at(20.0).lat, part.points.last().lat, 1e-4)
        assertTrue(part.points.all { it.ele == 100.0 })
    }
}
