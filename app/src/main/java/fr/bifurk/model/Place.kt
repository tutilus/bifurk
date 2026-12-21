package fr.bifurk.model

/**
 * Lieu choisi par l'utilisateur (résultat de recherche, et plus tard appui sur la carte).
 *
 * @property title ligne principale : nom du lieu ou « numéro rue » ;
 * @property detail ligne secondaire : rue, code postal et ville (vide si rien à ajouter).
 */
data class Place(val title: String, val detail: String, val position: LatLon)
