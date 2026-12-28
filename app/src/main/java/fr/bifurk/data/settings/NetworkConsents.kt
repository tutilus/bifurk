package fr.bifurk.data.settings

/**
 * Consentements réseau, accordés séparément (aucune donnée n'est envoyée sans accord).
 *
 * @property mapTiles téléchargement des tuiles du fond de carte (révèle la zone affichée) ;
 * @property geocoding recherche d'adresse (envoie le texte saisi et le centre de la carte, arrondi à 1 km environ) ;
 * @property routing calcul d'itinéraire sur le serveur (envoie les points du trajet).
 * @property poi téléchargement des points d'intérêt de toute la France (n'envoie rien du trajet) ;
 * @property answered l'utilisateur a validé l'écran de consentement au moins une fois ;
 * @property stopNames commune des arrêts d'un voyage (envoie leur position, arrondie à 1 km environ).
 */
data class NetworkConsents(
    val mapTiles: Boolean = false,
    val geocoding: Boolean = false,
    val routing: Boolean = false,
    val poi: Boolean = false,
    val answered: Boolean = false,
    val stopNames: Boolean = false,
)
