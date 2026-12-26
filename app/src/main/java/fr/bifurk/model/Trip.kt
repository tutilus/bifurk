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
    /** Voyage auquel il appartient, et sa place dedans ; `null` pour un trajet régulier. */
    val journeyId: Long? = null,
    val journeyRank: Int = 0,
    /** Garde le tracé exact d'un fichier GPX, au lieu d'être calculé. */
    val imported: Boolean = false,
)

/** Rappel affiché dans la liste des trajets. */
data class TripSummary(val variantId: String, val distanceM: Int, val durationS: Int, val ascentM: Int?)
