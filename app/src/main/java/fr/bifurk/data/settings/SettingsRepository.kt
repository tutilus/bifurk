package fr.bifurk.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Préférences de l'application, stockées dans DataStore. */
@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : ConsentStore {
    override val consents: Flow<NetworkConsents> = dataStore.data.map { p ->
        NetworkConsents(
            mapTiles = p[MAP_TILES] ?: false,
            geocoding = p[GEOCODING] ?: false,
            routing = p[ROUTING] ?: false,
            answered = p[ANSWERED] ?: false,
        )
    }

    override suspend fun saveConsents(consents: NetworkConsents) {
        dataStore.edit { p ->
            p[MAP_TILES] = consents.mapTiles
            p[GEOCODING] = consents.geocoding
            p[ROUTING] = consents.routing
            p[ANSWERED] = true
        }
    }

    private companion object {
        val MAP_TILES = booleanPreferencesKey("consent_map_tiles")
        val GEOCODING = booleanPreferencesKey("consent_geocoding")
        val ROUTING = booleanPreferencesKey("consent_routing")
        val ANSWERED = booleanPreferencesKey("consent_answered")
    }
}
