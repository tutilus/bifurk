package fr.bifurk

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import fr.bifurk.ui.consent.ConsentScreen
import fr.bifurk.ui.planning.ImportHost
import fr.bifurk.ui.planning.JourneyDraftScreen
import fr.bifurk.ui.planning.JourneyDraftViewModel
import fr.bifurk.ui.planning.JourneyMapScreen
import fr.bifurk.ui.planning.JourneysScreen
import fr.bifurk.ui.planning.PlanningScreen
import fr.bifurk.ui.planning.TripsScreen
import fr.bifurk.ui.settings.SettingsScreen
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    /** Fichier GPX reçu, pas encore lu. */
    private val incoming = MutableStateFlow<String?>(null)

    /** Une seule instance (`singleTask`) : un fichier ouvert pendant que Bifurk tourne arrive ici. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.gpxUri()?.let { incoming.value = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Après une rotation, ou rouvert depuis les applications récentes, le fichier a déjà été pris en charge.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) incoming.value = intent.gpxUri()
        enableEdgeToEdge()
        setContent {
            BifurkTheme {
                BifurkRoot(incoming)
            }
        }
    }
}

/** Fichier à ouvrir (`VIEW`) ou partagé (`SEND`) par une autre application. */
private fun Intent.gpxUri(): String? = when (action) {
    Intent.ACTION_VIEW -> data
    Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java)
    else -> null
}?.toString()

private enum class Screen { MAP, TRIPS, JOURNEYS, SETTINGS, JOURNEY, DRAFT }

/** Onglets, dans l'ordre. */
private enum class Tab(val screen: Screen, val label: String, val icon: ImageVector) {
    MAP(Screen.MAP, "Carte", BifurkIcons.Map),
    TRIPS(Screen.TRIPS, "Trajets", BifurkIcons.History),
    JOURNEYS(Screen.JOURNEYS, "Voyages", BifurkIcons.Journey),
}

@Composable
private fun BifurkRoot(
    incoming: MutableStateFlow<String?>,
    viewModel: MainViewModel = hiltViewModel(),
    draftViewModel: JourneyDraftViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(Screen.MAP) }
    var journeyId by rememberSaveable { mutableStateOf(0L) }
    // D'où vient la création ou le redécoupage d'un voyage : « Retour » y ramène.
    var draftFrom by rememberSaveable { mutableStateOf(Screen.JOURNEYS) }
    // L'écran principal montre une étape de ce voyage : il propose d'y revenir.
    var inJourney by rememberSaveable { mutableStateOf(false) }
    fun draft(from: Screen) {
        draftFrom = from
        screen = Screen.DRAFT
    }
    Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
        val content = Modifier.fillMaxSize().padding(padding)
        when (val s = state) {
            MainUiState.Loading -> Box(content, contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is MainUiState.AskConsent -> ConsentScreen(s.current, viewModel::saveConsents, content)
            // La carte passe sous les barres système ; le panneau gère lui-même les marges.
            is MainUiState.Ready -> {
                val file by incoming.collectAsStateWithLifecycle()
                ImportHost(file, onTaken = { incoming.value = null; inJourney = false; screen = Screen.MAP })
                // Une étape ouverte se quitte par « Retour » ; le clavier a besoin de toute la hauteur.
                val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                val tabs = Tab.entries.any { it.screen == screen } && !inJourney
                BackHandler(enabled = tabs && screen != Screen.MAP) { screen = Screen.MAP }
                Column(Modifier.fillMaxSize()) {
                    val bar = tabs && !typing
                    Box(Modifier.weight(1f).then(if (bar) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier)) {
                        when (screen) {
                            Screen.SETTINGS -> SettingsScreen(onBack = { screen = Screen.MAP })
                            Screen.TRIPS -> TripsScreen(
                                onOpen = { screen = Screen.MAP },
                                onContinue = {
                                    draftViewModel.start(it.places)
                                    draft(Screen.TRIPS)
                                },
                            )
                            Screen.JOURNEYS -> JourneysScreen(
                                onOpen = { journeyId = it; screen = Screen.JOURNEY },
                                onNew = {
                                    draftViewModel.start()
                                    draft(Screen.JOURNEYS)
                                },
                            )
                            Screen.DRAFT -> JourneyDraftScreen(
                                tilesAllowed = s.consents.mapTiles,
                                onBack = { screen = draftFrom },
                                onSaved = { journeyId = it; screen = Screen.JOURNEY },
                                viewModel = draftViewModel,
                            )
                            Screen.JOURNEY -> JourneyMapScreen(
                                journeyId = journeyId,
                                tilesAllowed = s.consents.mapTiles,
                                onBack = { screen = Screen.JOURNEYS },
                                onSplit = {
                                    draftViewModel.edit(it)
                                    draft(Screen.JOURNEY)
                                },
                                onOpenStage = { inJourney = true; screen = Screen.MAP },
                            )
                            Screen.MAP -> PlanningScreen(
                                tilesAllowed = s.consents.mapTiles,
                                onOpenSettings = { screen = Screen.SETTINGS },
                                onContinue = {
                                    draftViewModel.start(it)
                                    draft(Screen.MAP)
                                },
                                journeyId = journeyId.takeIf { inJourney },
                                bottomBar = bar,
                                onBackToJourney = { inJourney = false; screen = Screen.JOURNEY },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    if (bar) TabBar(screen) { screen = it }
                }
            }
        }
    }
}

@Composable
private fun TabBar(current: Screen, onSelect: (Screen) -> Unit) {
    val c = BifurkTheme.colors
    HorizontalDivider(color = c.line)
    NavigationBar(containerColor = c.surfaceRaised, tonalElevation = 0.dp) {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab.screen == current,
                onClick = { onSelect(tab.screen) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(tab.label, style = BifurkType.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = c.sapin,
                    selectedTextColor = c.sapin,
                    indicatorColor = c.sapinSoft,
                    unselectedIconColor = c.inkMuted,
                    unselectedTextColor = c.inkMuted,
                ),
            )
        }
    }
}
