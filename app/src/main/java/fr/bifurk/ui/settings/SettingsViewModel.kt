package fr.bifurk.ui.settings

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.bifurk.BuildConfig
import fr.bifurk.data.routing.DirectEngine
import fr.bifurk.data.routing.RoutingEngine
import fr.bifurk.data.routing.RoutingException
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.data.settings.NetworkConsents
import fr.bifurk.data.poi.PoiStore
import fr.bifurk.data.settings.PoiPreferences
import fr.bifurk.data.settings.PoiPreferencesStore
import fr.bifurk.data.settings.RoutingServer
import fr.bifurk.model.PoiCategory
import fr.bifurk.data.settings.RoutingServerStore
import fr.bifurk.data.settings.ServerUrlCheck
import fr.bifurk.data.settings.checkServerUrl
import fr.bifurk.model.LatLon
import fr.bifurk.model.RouteRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ServerTest {
    data object Idle : ServerTest
    data object Running : ServerTest
    data class Ok(val message: String) : ServerTest
    data class Failed(val message: String) : ServerTest
}

data class SettingsUiState(
    val consents: NetworkConsents = NetworkConsents(),
    val url: String = "",
    val apiKey: String = "",
    val urlError: String? = null,
    /** Les champs diffèrent de ce qui est enregistré. */
    val dirty: Boolean = false,
    val test: ServerTest = ServerTest.Idle,
    val poiCategories: List<PoiCategory> = emptyList(),
    val poiHidden: Set<String> = emptySet(),
    /** Distance autour du trajet, telle que saisie. */
    val poiRadius: String = "",
    val poiRadiusError: String? = null,
    /** Distance sans eau avant une alerte, telle que saisie. */
    val waterGap: String = "",
    val waterGapError: String? = null,
    /** Distance de l'arrivée où chercher un camping, telle que saisie. */
    val campsite: String = "",
    val campsiteError: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val consentStore: ConsentStore,
    private val serverStore: RoutingServerStore,
    @DirectEngine private val engine: RoutingEngine,
    private val poiPreferences: PoiPreferencesStore,
    poiStore: PoiStore,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState(poiCategories = poiStore.categories))
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()
    private var testJob: Job? = null

    init {
        viewModelScope.launch {
            val server = serverStore.routingServer.first()
            _state.update { it.copy(url = server.url.ifBlank { suggestedUrl() }, apiKey = server.apiKey) }
        }
        viewModelScope.launch {
            val saved = poiPreferences.poiPreferences.first()
            _state.update {
                it.copy(
                    poiRadius = saved.radiusM.toString(),
                    waterGap = saved.waterGapKm.toString(),
                    campsite = saved.campsiteKm.toString(),
                )
            }
            poiPreferences.poiPreferences.collect { p -> _state.update { it.copy(poiHidden = p.hidden) } }
        }
        viewModelScope.launch {
            consentStore.consents.collect { c -> _state.update { it.copy(consents = c) } }
        }
    }

    fun setPoiCategory(id: String, visible: Boolean) {
        viewModelScope.launch {
            poiPreferences.updatePoiPreferences { it.copy(hidden = if (visible) it.hidden - id else it.hidden + id) }
        }
    }

    /** Enregistrée dès qu'elle est valable. */
    fun onPoiRadiusChange(text: String) {
        val range = PoiPreferences.RADIUS_RANGE
        val radius = text.trim().toIntOrNull()?.takeIf { it in range }
        val error = if (radius == null) "Saisissez une distance de ${range.first} à ${range.last} m." else null
        _state.update { it.copy(poiRadius = text, poiRadiusError = error) }
        if (radius != null) viewModelScope.launch { poiPreferences.updatePoiPreferences { it.copy(radiusM = radius) } }
    }

    /** Enregistrée dès qu'elle est valable. */
    fun onWaterGapChange(text: String) {
        val range = PoiPreferences.WATER_GAP_RANGE
        val gap = text.trim().toIntOrNull()?.takeIf { it in range }
        val error = if (gap == null) "Saisissez une distance de ${range.first} à ${range.last} km." else null
        _state.update { it.copy(waterGap = text, waterGapError = error) }
        if (gap != null) viewModelScope.launch { poiPreferences.updatePoiPreferences { it.copy(waterGapKm = gap) } }
    }

    /** Enregistrée dès qu'elle est valable. */
    fun onCampsiteChange(text: String) {
        val range = PoiPreferences.CAMPSITE_RANGE
        val distance = text.trim().toIntOrNull()?.takeIf { it in range }
        val error = if (distance == null) "Saisissez une distance de ${range.first} à ${range.last} km." else null
        _state.update { it.copy(campsite = text, campsiteError = error) }
        if (distance != null) viewModelScope.launch { poiPreferences.updatePoiPreferences { it.copy(campsiteKm = distance) } }
    }

    fun setConsents(consents: NetworkConsents) {
        viewModelScope.launch { consentStore.saveConsents(consents) }
    }

    fun onUrlChange(url: String) =
        _state.update { it.copy(url = url, urlError = null, dirty = true, test = ServerTest.Idle) }

    fun onKeyChange(key: String) =
        _state.update { it.copy(apiKey = key, dirty = true, test = ServerTest.Idle) }

    /** Enregistre l'adresse et la clé si l'adresse est valide (champ vide : serveur retiré). */
    fun save(): Boolean {
        val s = _state.value
        if (s.url.isNotBlank()) {
            val check = checkServerUrl(s.url)
            if (check is ServerUrlCheck.Invalid) {
                _state.update { it.copy(urlError = check.reason) }
                return false
            }
        }
        viewModelScope.launch {
            serverStore.saveRoutingServer(RoutingServer(s.url.trim(), s.apiKey.trim()))
        }
        _state.update { it.copy(dirty = false, urlError = null) }
        return true
    }

    /**
     * Enregistre puis fait un petit calcul de test. Un trajet hors de la zone couverte prouve quand
     * même que le serveur répond et accepte la clé.
     */
    fun saveAndTest() {
        if (_state.value.url.isBlank()) {
            _state.update { it.copy(urlError = "Saisissez l'adresse du serveur.") }
            return
        }
        if (!save()) return
        testJob?.cancel()
        testJob = viewModelScope.launch {
            _state.update { it.copy(test = ServerTest.Running) }
            // Attend que l'enregistrement soit visible pour le moteur.
            serverStore.routingServer.first { it.url == _state.value.url.trim() }
            val result = try {
                engine.route(RouteRequest(listOf(TEST_FROM, TEST_TO), TEST_PROFILE))
                ServerTest.Ok("Le serveur répond et accepte la clé.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: RoutingException.OutOfArea) {
                ServerTest.Ok("Le serveur répond et accepte la clé (la zone de test n'est pas couverte).")
            } catch (e: RoutingException) {
                ServerTest.Failed(e.message.orEmpty())
            }
            _state.update { it.copy(test = result) }
        }
    }

    /** Sur l'émulateur, propose le serveur du poste de développement ; rien n'est enregistré sans l'utilisateur. */
    private fun suggestedUrl() =
        if (BuildConfig.DEBUG && Build.HARDWARE in EMULATOR_HARDWARE) DEV_SERVER_URL else ""

    companion object {
        /** Serveur Docker du poste de développement, vu depuis l'émulateur. */
        const val DEV_SERVER_URL = "http://10.0.2.2:17777"
        private val EMULATOR_HARDWARE = setOf("ranchu", "goldfish")
        /** Profil de Bifurk (pas de BRouter) : le test échoue si le serveur ne les a pas. */
        const val TEST_PROFILE = "short"
        private val TEST_FROM = LatLon(48.85660, 2.35220)
        private val TEST_TO = LatLon(48.85800, 2.35500)
    }
}
