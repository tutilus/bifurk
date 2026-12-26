package fr.bifurk.model

/**
 * Catégorie de `poi/categories.json` ; [name] désigne un point sans nom, [label] la catégorie entière ; [gpxType] et
 * [gpxSymbol] la décrivent dans un fichier GPX.
 */
data class PoiCategory(val id: String, val label: String, val name: String, val gpxType: String? = null, val gpxSymbol: String? = null) {
    companion object {
        /** Identifiants des catégories qui servent aussi aux alertes. */
        const val WATER = "water"
        const val CAMPSITE = "campsite"
    }
}

/**
 * Point d'intérêt d'OpenStreetMap.
 *
 * @property uncertain point d'eau dont la potabilité n'est pas indiquée ;
 * @property hours horaires au format `opening_hours` d'OSM.
 */
data class Poi(
    val category: PoiCategory,
    val position: LatLon,
    val name: String? = null,
    val hours: String? = null,
    val uncertain: Boolean = false,
) {
    val title: String get() = name ?: category.name
}

/** Point proche du trajet, à [gapM] du tracé (à vol d'oiseau), à hauteur de [distanceM] depuis le départ. */
data class RoutePoi(val poi: Poi, val distanceM: Double, val gapM: Double)
