package fr.bifurk.data.routing

import fr.bifurk.analysis.RouteSimilarity
import fr.bifurk.analysis.TrackPath
import fr.bifurk.model.LatLon
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RoutedTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Boucle proposée.
 *
 * @property bearing direction où elle s'éloigne du départ, en degrés depuis le nord ;
 * @property through lieux de passage qui la dessinent, sur le tracé ;
 * @property repeated part du parcours faite deux fois, de 0 à 1.
 */
data class Loop(val bearing: Int, val through: List<LatLon>, val track: RoutedTrack, val repeated: Double)

/**
 * Cherche des boucles d'une distance donnée : des points sur un cercle qui passe par le départ, dans plusieurs directions. Le
 * cercle grandit ou rétrécit jusqu'à la bonne distance. Le cache est laissé de côté : la plupart des essais ne servent pas.
 */
class LoopFinder @Inject constructor(@DirectEngine private val engine: RoutingEngine) {
    /**
     * @param distanceM distance voulue, tenue à 20 % près.
     * @return les meilleures boucles, de directions différentes ; vide si aucune ne convient.
     * @throws RoutingException si aucun calcul n'a abouti.
     */
    suspend fun find(start: LatLon, distanceM: Double, profile: ProfileRef): List<Loop> = coroutineScope {
        // Un serveur personnel n'a que quelques cœurs, et sert peut-être quelqu'un d'autre.
        val slots = Semaphore(PARALLEL)
        var found = emptyList<Loop>()
        for (points in POINTS) {
            val results = BEARINGS.map { bearing ->
                async { slots.withPermit { runCatchingRouting { fit(start, distanceM, profile, bearing, points) } } }
            }.awaitAll()
            if (found.isEmpty() && results.all { it.isFailure }) throw checkNotNull(results.first().exceptionOrNull())
            found = found + results.mapNotNull { it.getOrNull() }
            // Une autre forme ne sert que s'il manque de bonnes boucles : la moitié des calculs est souvent évitée.
            val good = found.filter { it.repeated <= GOOD_REPEATED && abs(it.track.lengthM - distanceM) <= distanceM * CLOSE }
            if (withContext(Dispatchers.Default) { distinct(good, distanceM) }.size == COUNT) break
        }
        withContext(Dispatchers.Default) { distinct(found, distanceM) }.map { loop ->
            async { slots.withPermit { withoutStubs(loop, start, distanceM, profile) } }
        }.awaitAll()
    }

    /** Un serveur peut limiter le débit : on ralentit au lieu d'abandonner. */
    private suspend fun route(request: RouteRequest): RoutedTrack {
        for (seconds in WAITS) {
            try {
                return engine.route(request)
            } catch (_: RoutingException.TooManyRequests) {
                delay(seconds * 1_000L)
            }
        }
        return engine.route(request)
    }

    /** Un point tombé au fond d'une impasse y fait un aller-retour : on le ramène là où elle commence. */
    private suspend fun withoutStubs(loop: Loop, start: LatLon, distanceM: Double, profile: ProfileRef): Loop {
        val moved = withContext(Dispatchers.Default) { leaveStubs(TrackPath(loop.track.points), loop.through) }
        if (moved == loop.through) return loop
        val track = try {
            route(RouteRequest(listOf(start) + moved + start, profile.name, profile.overrides))
        } catch (_: RoutingException) {
            return loop
        }
        val repeated = withContext(Dispatchers.Default) { repeated(TrackPath(track.points)) }
        val better = repeated < loop.repeated && abs(track.lengthM - distanceM) <= distanceM * ACCEPTED
        return if (better) Loop(loop.bearing, moved, track, repeated) else loop
    }

    private fun distinct(all: List<Loop>, distanceM: Double): List<Loop> {
        val found = all.sortedBy { it.repeated + abs(it.track.lengthM - distanceM) / distanceM / 2 }
        // Des allers-retours ne sont proposés que s'il n'y a rien d'autre, par exemple au fond d'une vallée.
        val good = found.filter { it.repeated <= MAX_REPEATED }.ifEmpty { found }
        return good.fold(emptyList()) { kept, loop ->
            if (kept.size == COUNT || kept.any { it.bearing == loop.bearing || RouteSimilarity.nearlySame(it.track.points, loop.track.points) }) kept else kept + loop
        }
    }

    private inline fun runCatchingRouting(action: () -> Loop?): Result<Loop?> = try {
        Result.success(action())
    } catch (e: RoutingException) {
        Result.failure(e)
    }

    private suspend fun fit(start: LatLon, distanceM: Double, profile: ProfileRef, bearing: Int, points: Int): Loop? {
        var radius = distanceM / DETOUR / (2 * PI)
        var best: Pair<RoutedTrack, List<LatLon>>? = null
        for (i in 1..TRIES) {
            val circle = circle(start, radius, bearing, points)
            val track = try {
                route(RouteRequest(listOf(start) + circle + start, profile.name, profile.overrides))
            } catch (e: RoutingException) {
                // Un cercle plus grand peut sortir de la zone couverte : le précédent reste bon.
                if (best == null) throw e else break
            }
            if (track.lengthM <= 0) return null
            if (best == null || abs(track.lengthM - distanceM) < abs(best.first.lengthM - distanceM)) best = track to circle
            if (abs(track.lengthM - distanceM) <= distanceM * CLOSE) break
            // Sans borne, un tracé minuscule (une île, une impasse) enverrait les points au bout du monde.
            radius = (radius * distanceM / track.lengthM).coerceAtMost(distanceM / 2)
        }
        val (track, circle) = best ?: return null
        if (abs(track.lengthM - distanceM) > distanceM * ACCEPTED) return null
        return withContext(Dispatchers.Default) {
            val path = TrackPath(track.points)
            Loop(bearing, circle.map { p -> path.nearest(p)?.let(path::positionAt) ?: p }, track, repeated(path))
        }
    }

    internal companion object {
        val BEARINGS = listOf(0, 60, 120, 180, 240, 300)
        val POINTS = listOf(3, 2)
        val WAITS = listOf(1, 2, 4)
        const val COUNT = 3
        const val TRIES = 3
        const val PARALLEL = 3
        const val CLOSE = 0.1
        const val ACCEPTED = 0.2
        const val GOOD_REPEATED = 0.15
        const val MAX_REPEATED = 0.35
        const val STUB_M = 200.0

        /** Une route fait en moyenne ce détour par rapport au cercle : mesuré autour de Clamecy et de Tonnerre. */
        const val DETOUR = 1.35
        const val METERS_PER_DEGREE = 111_195.0

        /** [points] points régulièrement espacés sur un cercle qui passe par [start] et s'étend vers [bearing]. */
        fun circle(start: LatLon, radiusM: Double, bearing: Int, points: Int): List<LatLon> {
            val angle = Math.toRadians(bearing.toDouble())
            val lonScale = METERS_PER_DEGREE * cos(Math.toRadians(start.lat))
            fun LatLon.towards(a: Double) = LatLon(lat + radiusM * cos(a) / METERS_PER_DEGREE, lon + radiusM * sin(a) / lonScale)
            val center = start.towards(angle)
            return (1..points).map { center.towards(angle + PI + 2 * PI * it / (points + 1)) }
        }

        /** Points de [through] ramenés à l'endroit où le tracé cesse de revenir sur ses pas ; inchangés ailleurs. */
        fun leaveStubs(path: TrackPath, through: List<LatLon>): List<LatLon> {
            val p = path.positions
            return through.map { point ->
                // Le bout de l'impasse est tout près du point, pas toujours dessus.
                val tip = p.indices.filter { it in 1 until p.lastIndex && p[it - 1] == p[it + 1] }
                    .minByOrNull { hypot(p[it].lat - point.lat, (p[it].lon - point.lon) * cos(Math.toRadians(point.lat))) }
                    ?.takeIf { hypot(p[it].lat - point.lat, (p[it].lon - point.lon) * cos(Math.toRadians(point.lat))) * METERS_PER_DEGREE < STUB_M }
                    ?: return@map point
                var k = 1
                while (tip - k - 1 >= 0 && tip + k + 1 <= p.lastIndex && p[tip - k - 1] == p[tip + k + 1]) k++
                // Un aller-retour qui remonte jusqu'au départ n'est pas une impasse.
                if (tip - k == 0) point else p[tip - k]
            }
        }

        /** Part de la longueur parcourue plusieurs fois, dans un sens ou dans l'autre. */
        fun repeated(path: TrackPath): Double {
            val p = path.positions
            if (p.size < 2) return 0.0
            val scale = cos(Math.toRadians(p.first().lat))
            val passes = HashMap<Set<LatLon>, Int>()
            val lengths = HashMap<Set<LatLon>, Double>()
            p.zipWithNext().filter { (a, b) -> a != b }.forEach { (a, b) ->
                val edge = setOf(a, b)
                passes.merge(edge, 1, Int::plus)
                lengths[edge] = hypot(a.lat - b.lat, (a.lon - b.lon) * scale)
            }
            val total = passes.entries.sumOf { (edge, n) -> n * lengths.getValue(edge) }
            val twice = passes.entries.filter { it.value > 1 }.sumOf { (edge, n) -> n * lengths.getValue(edge) }
            return if (total > 0) twice / total else 0.0
        }
    }
}
