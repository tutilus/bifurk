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

/** Résultat brut d'un calcul : tracé, voies traversées et totaux annoncés par le moteur. */
data class RoutedTrack(
    val points: List<TrackPoint>,
    val ways: List<WaySpan>,
    val lengthM: Int,
    /** Dénivelé positif lissé par le moteur ; le calcul de référence viendra d'ElevationAnalyzer. */
    val ascentM: Int?,
    /** Durée estimée par le profil du moteur ; remplacée plus tard par DurationModel. */
    val durationS: Int?,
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
