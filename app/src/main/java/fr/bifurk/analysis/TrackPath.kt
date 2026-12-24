package fr.bifurk.analysis

import fr.bifurk.model.LatLon
import fr.bifurk.model.TrackPoint
import kotlin.math.cos
import kotlin.math.hypot

/** Passe d'une distance depuis le départ à une position sur le tracé, et inversement. */
class TrackPath(points: List<TrackPoint>) {
    val positions: List<LatLon> = points.map { LatLon(it.lat, it.lon) }

    /** Distance (m) de chaque point depuis le départ, mesurée comme celle du profil altimétrique. */
    private val distances = ElevationAnalyzer.cumulativeDistances(points)

    val lengthM: Double get() = distances.lastOrNull() ?: 0.0

    fun distanceAt(index: Int): Double = distances[index]

    /** @return `null` si le tracé est vide. */
    fun positionAt(distanceM: Double): LatLon? {
        if (positions.isEmpty()) return null
        val d = distanceM.coerceIn(0.0, lengthM)
        val found = distances.binarySearch(d)
        if (found >= 0) return positions[found]
        val next = -found - 1
        val a = positions[next - 1]
        val b = positions[next]
        val t = (d - distances[next - 1]) / (distances[next] - distances[next - 1])
        return LatLon(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
    }

    /** Distance depuis le départ du point du tracé le plus proche de [position] ; `null` si le tracé est vide. */
    fun nearest(position: LatLon): Double? {
        if (positions.isEmpty()) return null
        // Repère plan centré sur la position : suffisant à l'échelle d'un appui sur la carte.
        val lonScale = cos(Math.toRadians(position.lat))
        fun x(p: LatLon) = (p.lon - position.lon) * lonScale
        fun y(p: LatLon) = p.lat - position.lat
        var best = 0.0
        var bestGap = hypot(x(positions[0]), y(positions[0]))
        for (i in 1..positions.lastIndex) {
            val ax = x(positions[i - 1])
            val ay = y(positions[i - 1])
            val dx = x(positions[i]) - ax
            val dy = y(positions[i]) - ay
            val square = dx * dx + dy * dy
            val t = if (square == 0.0) 0.0 else (-(ax * dx + ay * dy) / square).coerceIn(0.0, 1.0)
            val gap = hypot(ax + t * dx, ay + t * dy)
            if (gap < bestGap) {
                bestGap = gap
                best = distances[i - 1] + (distances[i] - distances[i - 1]) * t
            }
        }
        return best
    }

    /**
     * Distance depuis le départ de chaque point du trajet ([stops], départ et arrivée compris). Elles ne
     * décroissent jamais : sur une boucle ou un aller-retour, le point le plus proche ne suffit pas.
     */
    fun distancesOf(stops: List<LatLon>): List<Double> {
        if (positions.isEmpty() || stops.size < 2) return stops.map { 0.0 }
        // Pour chaque étape et chaque point du tracé : plus petit écart total sans revenir en arrière.
        val steps = stops.subList(1, stops.lastIndex)
        var total = DoubleArray(positions.size)
        val choices = steps.map { step ->
            val lonScale = cos(Math.toRadians(step.lat))
            val choice = IntArray(positions.size)
            val next = DoubleArray(positions.size)
            for (i in positions.indices) {
                val dx = (positions[i].lon - step.lon) * lonScale
                val dy = positions[i].lat - step.lat
                next[i] = total[i] + dx * dx + dy * dy
                choice[i] = i
                if (i > 0 && next[i - 1] <= next[i]) {
                    next[i] = next[i - 1]
                    choice[i] = choice[i - 1]
                }
            }
            total = next
            choice
        }
        var last = positions.lastIndex
        val found = choices.asReversed().map { choice ->
            last = choice[last]
            distances[last]
        }
        return listOf(0.0) + found.asReversed() + lengthM
    }

    /** Portion du tracé entre deux distances, extrémités interpolées comprises. */
    fun slice(fromM: Double, toM: Double): List<LatLon> {
        val start = positionAt(fromM) ?: return emptyList()
        val end = positionAt(toM) ?: return emptyList()
        val first = distances.binarySearch(fromM).let { if (it >= 0) it + 1 else -it - 1 }
        val inside = (first..distances.lastIndex).asSequence().takeWhile { distances[it] < toM }.map { positions[it] }
        return listOf(start) + inside + end
    }
}
