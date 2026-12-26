package fr.bifurk

import android.content.Intent
import android.net.Uri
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
import androidx.core.content.IntentCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import fr.bifurk.ui.consent.ConsentScreen
import fr.bifurk.ui.planning.ImportHost
import fr.bifurk.ui.planning.PlanningScreen
import fr.bifurk.ui.planning.TripsScreen
import fr.bifurk.ui.settings.SettingsScreen
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import fr.bifurk.ui.theme.BifurkTheme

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

private enum class Screen { MAP, SETTINGS, TRIPS }

@Composable
private fun BifurkRoot(incoming: MutableStateFlow<String?>, viewModel: MainViewModel = hiltViewModel()) {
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
            is MainUiState.Ready -> {
                val file by incoming.collectAsStateWithLifecycle()
                ImportHost(file, onTaken = { incoming.value = null; screen = Screen.MAP })
                when (screen) {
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
}
