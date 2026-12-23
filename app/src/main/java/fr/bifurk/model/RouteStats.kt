package fr.bifurk.model

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Profil altimétrique lissé, échantillonné à pas constant.
 *
 * @property elevations altitude (m) aux distances 0, [stepM], 2 × [stepM]… jusqu'à l'arrivée.
 */
data class ElevationProfile(
    val stepM: Double,
    val elevations: List<Double>,
    val ascentM: Int,
    val descentM: Int,
) {
    val lengthM: Double get() = stepM * (elevations.size - 1)

    /**
     * Pente (en %, positive en montée) de chaque pas du profil, mesurée sur [GRADE_WINDOW_M] autour de
     * lui : d'un pas à l'autre, l'altitude est trop imprécise.
     */
    val grades: List<Double> by lazy {
        val margin = ceil((GRADE_WINDOW_M / stepM - 1) / 2).toInt().coerceAtLeast(0)
        List((elevations.size - 1).coerceAtLeast(0)) { i ->
            val from = (i - margin).coerceAtLeast(0)
            val to = (i + 1 + margin).coerceAtMost(elevations.lastIndex)
            (elevations[to] - elevations[from]) / ((to - from) * stepM) * 100
        }
    }

    /** Altitude interpolée à [distanceM] du départ. */
    fun elevationAt(distanceM: Double): Double {
        val x = (distanceM / stepM).coerceIn(0.0, elevations.lastIndex.toDouble())
        val i = x.toInt().coerceAtMost((elevations.lastIndex - 1).coerceAtLeast(0))
        val next = elevations.getOrElse(i + 1) { elevations[i] }
        return elevations[i] + (next - elevations[i]) * (x - i)
    }

    fun gradeAt(distanceM: Double): Double =
        if (grades.isEmpty()) 0.0 else grades[(distanceM / stepM).toInt().coerceIn(grades.indices)]

    private companion object {
        const val GRADE_WINDOW_M = 100.0
    }
}

/** Pente d'un tronçon, par tranches de 3 %. Les descentes sont dans [EASY] : elles ne demandent pas d'effort. */
enum class SlopeClass(val label: String) {
    EASY("Moins de 3\u00A0%"),
    MODERATE("3 à 6\u00A0%"),
    STEEP("6 à 9\u00A0%"),
    HARD("9 à 12\u00A0%"),
    EXTREME("Plus de 12\u00A0%"),
    ;

    companion object {
        /** @param grade en %, arrondi à l'unité comme à l'affichage. */
        fun of(grade: Double): SlopeClass = entries[(grade.roundToInt() / 3).coerceIn(0, entries.lastIndex)]
    }
}

/** Chiffres d'un itinéraire calculés par l'application, quel que soit le moteur. */
data class RouteStats(
    val distanceM: Int,
    val durationS: Int,
    /** `null` si le tracé n'a pas d'altitude. */
    val elevation: ElevationProfile?,
    val classes: RouteClassification,
)
