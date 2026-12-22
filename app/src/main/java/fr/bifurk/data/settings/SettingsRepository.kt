package fr.bifurk.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Préférences de l'application, stockées dans DataStore. */
@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : ConsentStore, RoutingServerStore, BikeStore {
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

    override val routingServer: Flow<RoutingServer> = dataStore.data.map { p ->
        RoutingServer(url = p[SERVER_URL].orEmpty(), apiKey = p[SERVER_KEY].orEmpty())
    }

    override suspend fun saveRoutingServer(server: RoutingServer) {
        dataStore.edit { p ->
            p[SERVER_URL] = server.url.trim()
            p[SERVER_KEY] = server.apiKey.trim()
        }
    }

    override val bikeId: Flow<String?> = dataStore.data.map { it[BIKE] }

    override suspend fun saveBike(id: String) {
        dataStore.edit { it[BIKE] = id }
    }

    private companion object {
        val MAP_TILES = booleanPreferencesKey("consent_map_tiles")
        val GEOCODING = booleanPreferencesKey("consent_geocoding")
        val ROUTING = booleanPreferencesKey("consent_routing")
        val ANSWERED = booleanPreferencesKey("consent_answered")
        val SERVER_URL = stringPreferencesKey("routing_server_url")
        val BIKE = stringPreferencesKey("bike_type")
        val SERVER_KEY = stringPreferencesKey("routing_server_key")
    }
}
