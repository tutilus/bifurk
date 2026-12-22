package fr.bifurk.analysis

import fr.bifurk.model.ElevationProfile
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** Facteur appliqué à la vitesse sur le plat pour une pente donnée (en %, positive en montée). */
@Serializable
data class GradeFactor(val grade: Double, val factor: Double)

/** Vitesses d'un type de vélo (`profiles/bikes.json`). */
data class BikeSpeeds(
    val flatKmh: Double,
    val minKmh: Double,
    val maxKmh: Double,
    val gradeFactors: List<GradeFactor>,
) {
    init {
        require(minKmh > 0 && flatKmh in minKmh..maxKmh) { "vitesses incohérentes : $minKmh, $flatKmh, $maxKmh km/h" }
        require(gradeFactors.isNotEmpty() && gradeFactors.all { it.factor > 0 }) { "facteurs de pente absents ou nuls" }
        require(gradeFactors.zipWithNext().all { (a, b) -> a.grade < b.grade }) { "facteurs de pente non triés" }
    }

    /** Vitesse pour une pente en % : facteur interpolé entre deux lignes de la table, puis bornes. */
    fun speedKmh(grade: Double): Double {
        val next = gradeFactors.indexOfFirst { it.grade >= grade }
        val factor = when (next) {
            -1 -> gradeFactors.last().factor
            0 -> gradeFactors.first().factor
            else -> {
                val a = gradeFactors[next - 1]
                val b = gradeFactors[next]
                a.factor + (b.factor - a.factor) * (grade - a.grade) / (b.grade - a.grade)
            }
        }
        return (flatKmh * factor).coerceIn(minKmh, maxKmh)
    }
}

/** Durée estimée pas à pas, selon la pente du profil lissé. Les arrêts (feux, pauses) ne sont pas comptés. */
object DurationModel {
    /** @param elevation `null` : tout le trajet est supposé plat. */
    fun estimate(distanceM: Int, elevation: ElevationProfile?, speeds: BikeSpeeds): Int {
        val steps = elevation?.elevations?.zipWithNext { a, b -> (b - a) / elevation.stepM * 100 }.orEmpty()
        if (steps.isEmpty()) return (distanceM / metersPerSecond(speeds.flatKmh)).roundToInt()
        // La distance annoncée fait foi : elle est répartie également entre les pas du profil.
        val stepM = distanceM.toDouble() / steps.size
        return steps.sumOf { grade -> stepM / metersPerSecond(speeds.speedKmh(grade)) }.roundToInt()
    }

    private fun metersPerSecond(kmh: Double) = kmh / 3.6
}
