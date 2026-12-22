package fr.bifurk.analysis

import fr.bifurk.model.ElevationProfile
import fr.bifurk.model.TrackPoint
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dénivelé d'un tracé. Les altitudes SRTM sont bruitées : on rééchantillonne à pas constant, on
 * lisse par moyenne glissante, puis on ne compte que les montées et descentes d'au moins
 * [thresholdM] (hystérésis). Avec 3 m, un trajet plat au bord de la Seine donnait encore 70 m de D+,
 * contre 40 m environ pour BRouter.
 */
class ElevationAnalyzer(
    private val stepM: Double = 10.0,
    private val windowM: Double = 50.0,
    private val thresholdM: Double = 5.0,
) {
    init {
        require(stepM > 0 && windowM >= 0 && thresholdM > 0)
    }

    /** @return `null` si aucun point n'a d'altitude ou si le tracé est de longueur nulle. */
    fun analyze(points: List<TrackPoint>): ElevationProfile? {
        val distances = cumulativeDistances(points)
        // Un point sans altitude est ignoré : l'interpolation le remplace.
        val known = points.indices.filter { points[it].ele != null }
        val length = distances.lastOrNull() ?: return null
        if (known.isEmpty() || length <= 0.0) return null

        val steps = ceil(length / stepM).toInt()
        val step = length / steps
        val raw = resample(DoubleArray(known.size) { distances[known[it]] }, DoubleArray(known.size) { points[known[it]].ele!! }, steps, step)
        val smooth = smooth(raw, radius = (windowM / 2 / step).toInt())
        val (up, down) = cumulate(smooth)
        return ElevationProfile(step, smooth.asList(), up.roundToInt(), down.roundToInt())
    }

    private fun resample(x: DoubleArray, y: DoubleArray, steps: Int, step: Double): DoubleArray {
        var k = 0
        return DoubleArray(steps + 1) { i ->
            val d = i * step
            while (k < x.lastIndex && x[k + 1] < d) k++
            when {
                d <= x.first() -> y.first()
                k == x.lastIndex -> y.last()
                else -> y[k] + (y[k + 1] - y[k]) * (d - x[k]) / (x[k + 1] - x[k])
            }
        }
    }

    /** Moyenne glissante ; la fenêtre rétrécit aux extrémités et reste centrée, sans décaler le profil. */
    private fun smooth(values: DoubleArray, radius: Int): DoubleArray {
        val sums = DoubleArray(values.size + 1)
        values.forEachIndexed { i, v -> sums[i + 1] = sums[i] + v }
        return DoubleArray(values.size) { i ->
            val r = minOf(radius, i, values.lastIndex - i)
            (sums[i + r + 1] - sums[i - r]) / (2 * r + 1)
        }
    }

    /** Suit les sommets et les creux : un retournement ne compte qu'à partir de [thresholdM]. */
    private fun cumulate(values: DoubleArray): Pair<Double, Double> {
        var up = 0.0
        var down = 0.0
        var low = values.first()
        var high = values.first()
        var direction = 0
        for (v in values) {
            if (v > high) high = v
            if (v < low) low = v
            if (direction >= 0 && high - v >= thresholdM) {
                if (direction > 0) up += high - low
                direction = -1
                low = v
            } else if (direction <= 0 && v - low >= thresholdM) {
                if (direction < 0) down += high - low
                direction = 1
                high = v
            }
        }
        if (direction > 0) up += high - low
        if (direction < 0) down += high - low
        return up to down
    }

    companion object {
        private const val EARTH_RADIUS_M = 6_371_008.8

        internal fun cumulativeDistances(points: List<TrackPoint>): DoubleArray {
            val result = DoubleArray(points.size)
            for (i in 1 until points.size) result[i] = result[i - 1] + haversine(points[i - 1], points[i])
            return result
        }

        private fun haversine(a: TrackPoint, b: TrackPoint): Double {
            val lat1 = Math.toRadians(a.lat)
            val lat2 = Math.toRadians(b.lat)
            val h = sin((lat2 - lat1) / 2).pow(2) + cos(lat1) * cos(lat2) * sin(Math.toRadians(b.lon - a.lon) / 2).pow(2)
            return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceAtMost(1.0)))
        }
    }
}
