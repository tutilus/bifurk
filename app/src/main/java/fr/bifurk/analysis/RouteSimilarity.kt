package fr.bifurk.analysis

import fr.bifurk.model.TrackPoint
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot

/** Repère les variantes qui suivent le même couloir (même voie, ou voie parallèle toute proche). */
object RouteSimilarity {
    /** Une piste et la route qu'elle longe sont en général à moins de 40 m l'une de l'autre. */
    private const val CORRIDOR_M = 40.0
    private const val SAMPLE_M = 20.0
    private const val MIN_SHARE = 0.97
    private const val METERS_PER_DEGREE = 111_195.0

    /** Vrai si presque tout le tracé de chacun passe à moins de 40 m de l'autre. */
    fun nearlySame(a: List<TrackPoint>, b: List<TrackPoint>): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        val scale = METERS_PER_DEGREE * cos(Math.toRadians(a.first().lat))
        val sa = sample(a, scale)
        val sb = sample(b, scale)
        return covered(sa, sb) >= MIN_SHARE && covered(sb, sa) >= MIN_SHARE
    }

    /** Points en mètres, tous les 20 m au plus. */
    private fun sample(points: List<TrackPoint>, scale: Double): List<Pair<Double, Double>> {
        val xy = points.map { it.lon * scale to it.lat * METERS_PER_DEGREE }
        return xy.take(1) + xy.zipWithNext().flatMap { (p, q) ->
            val n = ceil(hypot(q.first - p.first, q.second - p.second) / SAMPLE_M).toInt().coerceAtLeast(1)
            (1..n).map { p.first + (q.first - p.first) * it / n to p.second + (q.second - p.second) * it / n }
        }
    }

    private fun covered(points: List<Pair<Double, Double>>, other: List<Pair<Double, Double>>): Double {
        // Grille de cases de 40 m : un voisin est forcément dans l'une des neuf cases autour.
        fun cell(v: Double) = floor(v / CORRIDOR_M).toLong()
        val grid = other.groupBy { cell(it.first) to cell(it.second) }
        val near = points.count { (x, y) ->
            (-1L..1L).any { i ->
                (-1L..1L).any { j ->
                    grid[cell(x) + i to cell(y) + j].orEmpty().any { hypot(it.first - x, it.second - y) <= CORRIDOR_M }
                }
            }
        }
        return near.toDouble() / points.size
    }
}
