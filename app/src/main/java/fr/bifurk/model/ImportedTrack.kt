package fr.bifurk.model

/** Tracé venu d'un fichier GPX, gardé tel quel : sans voies OSM, donc sans classification. */
data class ImportedTrack(
    val name: String,
    /** Départ et arrivée. */
    val places: List<Place>,
    val track: RoutedTrack,
)
