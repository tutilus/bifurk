package fr.bifurk.model

/** Sécurité d'un tronçon. Règles : `segment-classification.json`. */
enum class SafetyClass(val label: String) {
    /** Tout aménagement cyclable : voie verte, piste, bande, voie partagée. */
    CYCLING("Voies cyclables"),

    /** Chemin ou trottoir : sans voitures, mais sans aménagement cyclable. Compte comme sécurisé. */
    OFF_ROAD("Hors chaussée"),

    /** Rue ou petite route peu circulée, à 50 km/h ou moins (ou sans limitation indiquée). Compte comme sécurisé. */
    QUIET("Faible circulation"),
    OTHER("Autres voies"),
}

/** Nature d'un tronçon. */
enum class WayType(val label: String) {
    GREENWAY("Voie verte"),
    TRACK("Piste cyclable"),
    LANE("Bande cyclable"),
    SHARED("Voie partagée"),
    ROAD("Route"),
    PATH("Chemin"),
    PEDESTRIAN("Voie piétonne"),
}

/** Portion de tracé classée sur les deux axes (points [start]..[end] inclus). */
data class ClassifiedSpan(
    val start: Int,
    val end: Int,
    val lengthM: Int,
    val safety: SafetyClass,
    val type: WayType,
)

/**
 * Tracé classé.
 *
 * @property safeRatio part de la distance dans les catégories sûres, de 0 à 1 ; `null` sans tronçon.
 */
data class RouteClassification(val spans: List<ClassifiedSpan>, val safeRatio: Double?) {
    private val total = spans.sumOf { it.lengthM }

    fun share(safety: SafetyClass): Double = share { it.safety == safety }
    fun share(type: WayType): Double = share { it.type == type }

    private fun share(match: (ClassifiedSpan) -> Boolean) =
        if (total == 0) 0.0 else spans.filter(match).sumOf { it.lengthM }.toDouble() / total
}
