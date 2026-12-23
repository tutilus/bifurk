package fr.bifurk

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import fr.bifurk.ui.consent.ConsentScreen
import fr.bifurk.ui.planning.PlanningScreen
import fr.bifurk.ui.planning.TripsScreen
import fr.bifurk.ui.settings.SettingsScreen
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import fr.bifurk.ui.theme.BifurkTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BifurkTheme {
                BifurkRoot()
            }
        }
    }
}

private enum class Screen { MAP, SETTINGS, TRIPS }

@Composable
private fun BifurkRoot(viewModel: MainViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(Screen.MAP) }
    Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
        val content = Modifier.fillMaxSize().padding(padding)
        when (val s = state) {
            MainUiState.Loading -> Box(content, contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is MainUiState.AskConsent -> ConsentScreen(s.current, viewModel::saveConsents, content)
            // La carte passe sous les barres système ; le panneau gère lui-même les marges.
            is MainUiState.Ready -> when (screen) {
                Screen.SETTINGS -> SettingsScreen(onBack = { screen = Screen.MAP })
                Screen.TRIPS -> TripsScreen(onBack = { screen = Screen.MAP })
                Screen.MAP -> PlanningScreen(
                    tilesAllowed = s.consents.mapTiles,
                    onOpenSettings = { screen = Screen.SETTINGS },
                    onOpenTrips = { screen = Screen.TRIPS },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
