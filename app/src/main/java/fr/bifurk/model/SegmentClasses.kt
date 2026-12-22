package fr.bifurk.model

/** Aménagement cyclable, du plus sûr au moins sûr. Règles : `segment-classification.json`. */
enum class CyclingClass(val label: String) {
    TRACK("Piste cyclable"),
    DEDICATED("Voie dédiée"),
    SHARED("Voie partagée"),

    /** Chemin, trottoir ou aire piétonne : sans voitures, mais sans aménagement cyclable. Compte comme sécurisé. */
    OFF_ROAD("Hors chaussée"),

    /** Rue ou route sans aménagement, à 50 km/h ou moins. Ne compte pas comme sécurisée. */
    SLOW("Voie lente"),

    /** Route sans aménagement à plus de 50 km/h. */
    OTHER("Autres voies"),
}

/** Type de voie, selon son revêtement. */
enum class SurfaceClass(val label: String) {
    ROAD("Route"),
    PATH("Chemin"),
    ROUGH("Terre ou voie abîmée"),
    OTHER("Autres"),
}

/** Portion de tracé classée sur les deux axes (points [start]..[end] inclus). */
data class ClassifiedSpan(
    val start: Int,
    val end: Int,
    val lengthM: Int,
    val cycling: CyclingClass,
    val surface: SurfaceClass,
)

/**
 * Tracé classé.
 *
 * @property safeRatio part de la distance dans les catégories sûres, de 0 à 1 ; `null` sans tronçon.
 */
data class RouteClassification(val spans: List<ClassifiedSpan>, val safeRatio: Double?) {
    private val total = spans.sumOf { it.lengthM }

    fun share(cycling: CyclingClass): Double = share { it.cycling == cycling }
    fun share(surface: SurfaceClass): Double = share { it.surface == surface }

    private fun share(match: (ClassifiedSpan) -> Boolean) =
        if (total == 0) 0.0 else spans.filter(match).sumOf { it.lengthM }.toDouble() / total
}
