package fr.bifurk.model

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
)

/** Chiffres d'un itinéraire calculés par l'application, quel que soit le moteur. */
data class RouteStats(
    val distanceM: Int,
    val durationS: Int,
    /** `null` si le tracé n'a pas d'altitude. */
    val elevation: ElevationProfile?,
    val classes: RouteClassification,
)
