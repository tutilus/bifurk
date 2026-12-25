package fr.bifurk.data.settings

import kotlinx.coroutines.flow.Flow

/**
 * Affichage des points d'intérêt.
 *
 * @property hidden catégories décochées : une catégorie ajoutée plus tard sera visible ;
 * @property radiusM distance de part et d'autre du trajet.
 */
data class PoiPreferences(
    val shown: Boolean = false,
    val hidden: Set<String> = emptySet(),
    val radiusM: Int = DEFAULT_RADIUS_M,
) {
    companion object {
        const val DEFAULT_RADIUS_M = 1_000
        val RADIUS_RANGE = 50..5_000
    }
}

interface PoiPreferencesStore {
    val poiPreferences: Flow<PoiPreferences>
    suspend fun updatePoiPreferences(change: (PoiPreferences) -> PoiPreferences)
}
