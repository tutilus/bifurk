package fr.bifurk.ui.consent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.bifurk.data.settings.NetworkConsents

/** Premier lancement : chaque usage réseau est expliqué et activé séparément. */
@Composable
fun ConsentScreen(
    initial: NetworkConsents,
    onValidate: (NetworkConsents) -> Unit,
    modifier: Modifier = Modifier,
) {
    var tiles by rememberSaveable { mutableStateOf(initial.mapTiles) }
    var geocoding by rememberSaveable { mutableStateOf(initial.geocoding) }
    var routing by rememberSaveable { mutableStateOf(initial.routing) }
    var poi by rememberSaveable { mutableStateOf(initial.poi) }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Bienvenue dans Bifurk", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Bifurk n'envoie aucune donnée sans votre accord. Quatre fonctions utilisent internet ; " +
                "activez celles que vous acceptez. Vous pourrez changer d'avis dans les réglages.",
        )
        ConsentItem(
            title = "Fond de carte",
            text = "Télécharge les images de la carte depuis OpenFreeMap. Le serveur voit la zone affichée.",
            checked = tiles,
            onChange = { tiles = it },
        )
        ConsentItem(
            title = "Recherche d'adresse",
            text = "Envoie au service Photon le texte que vous tapez, et le centre de la carte à 1 km près pour proposer " +
                "d'abord les adresses proches.",
            checked = geocoding,
            onChange = { geocoding = it },
        )
        ConsentItem(
            title = "Calcul d'itinéraire en ligne",
            text = "Envoie les points de départ, d'étape et d'arrivée au serveur de routage Bifurk. " +
                "Sans cela, le calcul ne sera possible qu'avec des données téléchargées sur le téléphone.",
            checked = routing,
            onChange = { routing = it },
        )
        ConsentItem(
            title = "Points d'intérêt",
            text = "Télécharge depuis GitHub les points d'eau, restaurants, boulangeries, cafés, toilettes publiques et campings de " +
                "France, au plus une fois par semaine. Votre trajet n'est pas envoyé.",
            checked = poi,
            onChange = { poi = it },
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onValidate(NetworkConsents(tiles, geocoding, routing, poi, answered = true)) },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Continuer") }
    }
}

@Composable
private fun ConsentItem(title: String, text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
