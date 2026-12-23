package fr.bifurk.model

/** Point du tracé ; l'altitude manque parfois (hors couverture SRTM). */
data class TrackPoint(val lat: Double, val lon: Double, val ele: Double?)

/**
 * Portion de tracé sur une même voie OSM : points [start]..[end] (inclus) de [RoutedTrack.points].
 *
 * @property tags tags OSM de la voie, tels que BRouter les fournit ;
 * @property reversed la voie est parcourue dans le sens inverse de son dessin OSM (utile pour les
 *   aménagements à sens unique comme les doubles-sens cyclables).
 */
data class WaySpan(
    val start: Int,
    val end: Int,
    val lengthM: Int,
    val tags: Map<String, String>,
    val reversed: Boolean,
)

/**
 * Résultat brut d'un calcul : tracé, voies traversées et longueur. Durée et dénivelé : voir [RouteStats].
 *
 * @property outdatedSince date (ms) d'un ancien calcul, repris parce que le serveur est injoignable ;
 *   `null` pour un résultat à jour.
 */
data class RoutedTrack(
    val points: List<TrackPoint>,
    val ways: List<WaySpan>,
    val lengthM: Int,
    val outdatedSince: Long? = null,
)

/**
 * @property profile nom du profil côté moteur (fichier `.brf` sans extension) ;
 * @property overrides variables du profil surchargées pour cette requête.
 */
data class RouteRequest(
    val waypoints: List<LatLon>,
    val profile: String,
    val overrides: Map<String, String> = emptyMap(),
) {
    init {
        require(waypoints.size >= 2) { "il faut au moins un départ et une arrivée" }
    }
}
