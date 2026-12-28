package fr.bifurk.data.routing

import fr.bifurk.analysis.StagePlanner
import fr.bifurk.analysis.TrackPath
import fr.bifurk.model.LatLon
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.TrackPoint
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.roundToInt

class LoopFinderTest {
    private val start = LatLon(47.46, 3.52)
    private val requests = mutableListOf<RouteRequest>()

    /** Routes droites, [detour] fois plus longues qu'à vol d'oiseau. */
    private fun finder(detour: Double = 1.0, answer: (RouteRequest) -> List<LatLon> = { it.waypoints }) = LoopFinder(
        object : RoutingEngine {
            override suspend fun route(request: RouteRequest): RoutedTrack {
                requests += request
                val points = answer(request)
                val length = points.zipWithNext().sumOf { (a, b) -> StagePlanner.distance(a, b) } * detour
                return RoutedTrack(points.map { TrackPoint(it.lat, it.lon, null) }, emptyList(), length.roundToInt())
            }
        },
    )
    private val profile = ProfileRef("safe", emptyMap())

    @Test
    fun `des boucles de la bonne distance, dans des directions différentes`() = runTest {
        for (detour in listOf(1.0, 1.4, 2.0)) {
            val loops = finder(detour).find(start, 40_000.0, profile)
            assertEquals(LoopFinder.COUNT, loops.size)
            assertEquals(3, loops.map { it.bearing }.toSet().size)
            assertTrue(loops.all { it.track.lengthM in 36_000..44_000 && it.repeated == 0.0 })
        }
        assertTrue(requests.all { it.waypoints.first() == start && it.waypoints.last() == start })
    }

    @Test
    fun `le cercle passe par le départ et s'étend du bon côté`() {
        val east = LoopFinder.circle(start, 5_000.0, 90, 3)
        assertEquals(10_000.0, StagePlanner.distance(start, east[1]), 50.0)
        assertTrue(east.all { it.lon > start.lon })
        assertEquals(start.lat, east[1].lat, 1e-6)
    }

    @Test
    fun `les allers-retours passent en dernier recours`() = runTest {
        // Vers le nord seulement, une vraie boucle ; ailleurs, on revient sur ses pas.
        fun backAndForth(r: RouteRequest) = if (r.waypoints[1].lat > start.lat && r.waypoints.last { it != start }.lat > start.lat) r.waypoints else listOf(start, r.waypoints[1], start)
        assertTrue(finder(answer = ::backAndForth).find(start, 40_000.0, profile).all { it.repeated == 0.0 })
        val only = finder { listOf(start, it.waypoints[1], start) }.find(start, 40_000.0, profile)
        assertTrue(only.isNotEmpty() && only.all { it.repeated == 1.0 })
        assertEquals(0.0, LoopFinder.repeated(TrackPath(emptyList())), 0.0)
    }

    @Test
    fun `la seconde forme n'est essayée que s'il manque des boucles`() = runTest {
        finder(LoopFinder.DETOUR).find(start, 40_000.0, profile)
        assertTrue("${requests.size}", requests.size <= LoopFinder.BEARINGS.size * LoopFinder.TRIES)
        assertTrue(requests.all { it.waypoints.size == 5 })
    }

    @Test
    fun `un serveur qui limite le débit est ménagé`() = runTest {
        var refused = 0
        val loops = finder { if (refused++ < 5) throw RoutingException.TooManyRequests() else it.waypoints }.find(start, 40_000.0, profile)
        assertEquals(LoopFinder.COUNT, loops.size)
        try {
            finder { throw RoutingException.TooManyRequests() }.find(start, 40_000.0, profile)
            fail("échec attendu")
        } catch (_: RoutingException.TooManyRequests) {
        }
    }

    @Test
    fun `un point au fond d'une impasse revient à son entrée`() {
        fun p(lat: Double, lon: Double) = LatLon(47 + lat / 100, 3 + lon / 100)
        val (a, b, fork, mid, tip, c) = listOf(p(0.0, 0.0), p(1.0, 0.0), p(2.0, 0.0), p(2.0, 0.3), p(2.0, 0.6), p(1.0, 2.0))
        val path = TrackPath(listOf(a, b, fork, mid, tip, mid, fork, c, a).map { TrackPoint(it.lat, it.lon, null) })
        assertEquals(listOf(fork, c), LoopFinder.leaveStubs(path, listOf(tip, c)))
        val back = TrackPath(listOf(a, b, fork, b, a).map { TrackPoint(it.lat, it.lon, null) })
        assertEquals("aller-retour complet", listOf(fork), LoopFinder.leaveStubs(back, listOf(fork)))
    }

    private operator fun <T> List<T>.component6() = this[5]

    @Test
    fun `un calcul raté n'arrête pas les autres, tous ratés le disent`() = runTest {
        val some = finder { r -> if (r.waypoints.any { it.lat > start.lat + 0.01 }) throw RoutingException.OutOfArea("mer") else r.waypoints }.find(start, 40_000.0, profile)
        assertTrue(some.isNotEmpty())
        try {
            finder { throw RoutingException.Unauthorized() }.find(start, 40_000.0, profile)
            fail("échec attendu")
        } catch (_: RoutingException.Unauthorized) {
        }
        assertTrue("distance impossible", finder { listOf(start, LatLon(47.461, 3.52), start) }.find(start, 40_000.0, profile).isEmpty())
    }
}
