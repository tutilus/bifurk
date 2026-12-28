package fr.bifurk.model

/**
 * Lieu choisi par l'utilisateur (résultat de recherche, et plus tard appui sur la carte).
 *
 * @property title ligne principale : nom du lieu ou « numéro rue » ;
 * @property detail ligne secondaire : rue, code postal et ville (vide si rien à ajouter) ;
 * @property stay nature du lieu où l'on dort ; `null` pour un simple point.
 */
data class Place(val title: String, val detail: String, val position: LatLon, val stay: Stay? = null)

/** Où l'on dort, à la fin d'une étape de voyage. */
enum class Stay {
    CAMPSITE,

    /** Lieu réservé. */
    LODGING,
    BIVOUAC,
    ;

    /** Dit où dort l'utilisateur : absent d'un export, sauf demande. */
    val private: Boolean get() = this != CAMPSITE
}
