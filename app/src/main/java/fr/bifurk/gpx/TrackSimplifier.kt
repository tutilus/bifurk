package fr.bifurk.gpx

import fr.bifurk.model.TrackPoint
import java.util.PriorityQueue
import kotlin.math.cos
import kotlin.math.hypot

/**
 * Douglas-Peucker avec un nombre de points imposé plutôt qu'une tolérance : on ajoute à chaque fois le
 * point le plus éloigné du tracé simplifié, jusqu'à la limite. L'altitude n'est pas prise en compte.
 */
object TrackSimplifier {
    private const val METERS_PER_DEGREE = 111_195.0

    private class Span(val from: Int, val to: Int, val farthest: Int, val gap: Double)

    /**
     * @param minGapM s'arrête plus tôt, dès que le tracé simplifié passe à moins de cette distance de tous les points.
     * @return au plus [maxPoints] points de [points], dans l'ordre, départ et arrivée compris.
     */
    fun simplify(points: List<TrackPoint>, maxPoints: Int, minGapM: Double = 0.0): List<TrackPoint> {
        require(maxPoints >= 2) { "il faut garder au moins le départ et l'arrivée" }
        if (points.size <= maxPoints && minGapM == 0.0) return points
        // Repère plan : l'échelle des longitudes varie peu sur la longueur d'un trajet à vélo.
        val scale = cos(Math.toRadians(points[points.size / 2].lat))
        val x = DoubleArray(points.size) { points[it].lon * scale }
        val y = DoubleArray(points.size) { points[it].lat }

        val keep = BooleanArray(points.size)
        keep[0] = true
        keep[points.lastIndex] = true
        val queue = PriorityQueue<Span>(compareByDescending { it.gap })
        fun add(from: Int, to: Int) {
            if (to - from < 2) return
            var farthest = from + 1
            var gap = -1.0
            for (i in from + 1 until to) {
                val d = distance(x[i], y[i], x[from], y[from], x[to], y[to])
                if (d > gap) {
                    gap = d
                    farthest = i
                }
            }
            queue += Span(from, to, farthest, gap)
        }
        add(0, points.lastIndex)
        repeat(maxPoints - 2) {
            val span = queue.poll()?.takeIf { it.gap * METERS_PER_DEGREE >= minGapM } ?: return@repeat
            keep[span.farthest] = true
            add(span.from, span.farthest)
            add(span.farthest, span.to)
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    /** Distance au segment, et non à la droite : un aller-retour garde son point de demi-tour. */
    private fun distance(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = bx - ax
        val dy = by - ay
        val square = dx * dx + dy * dy
        val t = if (square == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / square).coerceIn(0.0, 1.0)
        return hypot(px - ax - t * dx, py - ay - t * dy)
    }
}
