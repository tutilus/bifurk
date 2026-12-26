package fr.bifurk.data.settings

import kotlinx.coroutines.flow.Flow

/**
 * Affichage des points d'intérêt.
 *
 * @property hidden catégories décochées : une catégorie ajoutée plus tard sera visible ;
 * @property radiusM distance de part et d'autre du trajet ;
 * @property waterGapKm distance sans eau potable à partir de laquelle prévenir, 0 pour ne jamais le faire ;
 * @property campsiteKm distance de l'arrivée où chercher un camping, 0 pour ne jamais prévenir.
 */
data class PoiPreferences(
    val shown: Boolean = false,
    val hidden: Set<String> = emptySet(),
    val radiusM: Int = DEFAULT_RADIUS_M,
    val waterGapKm: Int = DEFAULT_WATER_GAP_KM,
    val campsiteKm: Int = DEFAULT_CAMPSITE_KM,
) {
    companion object {
        const val DEFAULT_RADIUS_M = 500
        val RADIUS_RANGE = 50..5_000
        const val DEFAULT_WATER_GAP_KM = 30
        val WATER_GAP_RANGE = 0..200
        const val DEFAULT_CAMPSITE_KM = 5
        val CAMPSITE_RANGE = 0..50
    }
}

interface PoiPreferencesStore {
    val poiPreferences: Flow<PoiPreferences>
    suspend fun updatePoiPreferences(change: (PoiPreferences) -> PoiPreferences)
}
