package fr.bifurk.model

/** Trajet enregistré par l'utilisateur. Les tracés n'en font pas partie : ils se recalculent, ou viennent du cache. */
data class Trip(
    val id: Long,
    val name: String,
    /** Départ, étapes et arrivée, dans l'ordre. */
    val places: List<Place>,
    val bikeId: String,
    /** Chiffres de la variante choisie ; `null` si aucun calcul n'avait abouti. */
    val summary: TripSummary?,
)

/** Rappel affiché dans la liste des trajets. */
data class TripSummary(val variantId: String, val distanceM: Int, val durationS: Int, val ascentM: Int?)
