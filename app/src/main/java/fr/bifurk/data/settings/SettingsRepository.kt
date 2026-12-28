package fr.bifurk.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Préférences de l'application, stockées dans DataStore. */
@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : ConsentStore, RoutingServerStore, BikeStore, PoiPreferencesStore {
    override val consents: Flow<NetworkConsents> = dataStore.data.map { p ->
        NetworkConsents(
            mapTiles = p[MAP_TILES] ?: false,
            geocoding = p[GEOCODING] ?: false,
            routing = p[ROUTING] ?: false,
            poi = p[POI] ?: false,
            answered = p[ANSWERED] ?: false,
            stopNames = p[STOP_NAMES] ?: false,
        )
    }

    override suspend fun saveConsents(consents: NetworkConsents) {
        dataStore.edit { p ->
            p[MAP_TILES] = consents.mapTiles
            p[GEOCODING] = consents.geocoding
            p[ROUTING] = consents.routing
            p[POI] = consents.poi
            p[STOP_NAMES] = consents.stopNames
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

    override val poiPreferences: Flow<PoiPreferences> = dataStore.data.map(::readPoi)

    override suspend fun updatePoiPreferences(change: (PoiPreferences) -> PoiPreferences) {
        dataStore.edit { p ->
            val new = change(readPoi(p))
            p[POI_SHOWN] = new.shown
            p[POI_HIDDEN] = new.hidden
            p[POI_RADIUS] = new.radiusM
            p[POI_WATER_GAP] = new.waterGapKm
            p[POI_CAMPSITE] = new.campsiteKm
        }
    }

    private fun readPoi(p: Preferences) = PoiPreferences(
        shown = p[POI_SHOWN] ?: false,
        hidden = p[POI_HIDDEN].orEmpty(),
        radiusM = p[POI_RADIUS] ?: PoiPreferences.DEFAULT_RADIUS_M,
        waterGapKm = p[POI_WATER_GAP] ?: PoiPreferences.DEFAULT_WATER_GAP_KM,
        campsiteKm = p[POI_CAMPSITE] ?: PoiPreferences.DEFAULT_CAMPSITE_KM,
    )

    private companion object {
        val MAP_TILES = booleanPreferencesKey("consent_map_tiles")
        val GEOCODING = booleanPreferencesKey("consent_geocoding")
        val ROUTING = booleanPreferencesKey("consent_routing")
        val STOP_NAMES = booleanPreferencesKey("consent_stop_names")
        val POI = booleanPreferencesKey("consent_poi")
        val POI_SHOWN = booleanPreferencesKey("poi_shown")
        val POI_HIDDEN = stringSetPreferencesKey("poi_hidden")
        val POI_RADIUS = intPreferencesKey("poi_radius_m")
        val POI_WATER_GAP = intPreferencesKey("poi_water_gap_km")
        val POI_CAMPSITE = intPreferencesKey("poi_campsite_km")
        val ANSWERED = booleanPreferencesKey("consent_answered")
        val SERVER_URL = stringPreferencesKey("routing_server_url")
        val BIKE = stringPreferencesKey("bike_type")
        val SERVER_KEY = stringPreferencesKey("routing_server_key")
    }
}
