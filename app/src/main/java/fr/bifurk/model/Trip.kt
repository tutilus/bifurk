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
    /** Remarque libre de l'utilisateur ; vide s'il n'y en a pas. */
    val note: String = "",
    /** Nature de son arrivée, quand une autre étape la suit dans le voyage. */
    val arrival: StopKind = StopKind.FIXED,
    /** Gardé par l'utilisateur ; sinon, il fait partie de l'historique, limité aux plus récents. */
    val pinned: Boolean = true,
    /** Dernier enregistrement (ms). */
    val updatedAt: Long = 0,
)

/** Pourquoi une étape d'un voyage s'arrête là. */
enum class StopKind {
    /** Proposé par le découpage : un autre découpage le retire. */
    AUTO,

    /** Lieu de passage choisi, où le découpage s'arrête : le parcours continue d'y passer. */
    VIA,

    /** Arrêt voulu par l'utilisateur : tout découpage le respecte. */
    FIXED,
}

/** Rappel affiché dans la liste des trajets. */
data class TripSummary(val variantId: String, val distanceM: Int, val durationS: Int, val ascentM: Int?)
