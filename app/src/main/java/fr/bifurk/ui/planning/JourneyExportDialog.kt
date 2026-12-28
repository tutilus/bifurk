package fr.bifurk.ui.planning

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.content.ActivityNotFoundException
import fr.bifurk.model.Journey
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

/** Export d'un voyage : un fichier GPX par étape, dans un dossier ou partagés ensemble. */
@Composable
internal fun JourneyExportDialog(
    journey: Journey,
    state: JourneyExportState,
    canAddPois: Boolean,
    onSave: (folder: String, withPois: Boolean, withStays: Boolean) -> Unit,
    onShare: (withPois: Boolean, withStays: Boolean) -> Unit,
    onShareFailed: () -> Unit,
    onClose: () -> Unit,
) {
    val c = BifurkTheme.colors
    val context = LocalContext.current
    val count = journey.trips.size
    val files = if (count > 1) "$count fichiers" else "1 fichier"
    var withStays by rememberSaveable { mutableStateOf(false) }
    val hasStays = journey.trips.any { trip -> trip.places.any { it.stay?.private == true } }
    var withPois by rememberSaveable { mutableStateOf(false) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onSave(uri.toString(), withPois, withStays)
    }
    LaunchedEffect(state) {
        if (state is JourneyExportState.ReadyToShare) {
            if (context.shareGpx(state.uris)) onClose() else onShareFailed()
        }
    }
    val ready = state == JourneyExportState.Idle || state is JourneyExportState.Failed
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (state == JourneyExportState.Saved) "Voyage enregistré" else "Exporter « ${journey.name} »", style = BifurkType.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (state) {
                    JourneyExportState.Saved -> Text("$files GPX dans le dossier choisi.", style = BifurkType.body, color = c.ink)
                    is JourneyExportState.Working -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(24.dp), color = c.sapin, strokeWidth = 2.dp)
                        Text("Étapes prêtes : ${state.done} sur $count", style = BifurkType.body, color = c.ink)
                    }
                    else -> {
                        Text("Un fichier GPX par étape, numérotés dans l'ordre du voyage : $files.", style = BifurkType.body, color = c.ink)
                        if (canAddPois) CheckRow("Ajouter les points d'intérêt choisis dans les réglages", withPois) { withPois = it }
                        if (hasStays) CheckRow("Ajouter les logements et bivouacs. Même sans cela, le tracé y mène.", withStays) { withStays = it }
                        if (state is JourneyExportState.Failed) Text(state.message, style = BifurkType.bodySm, color = c.brique)
                    }
                }
            }
        },
        confirmButton = {
            if (ready) {
                TextButton(
                    onClick = {
                        try {
                            pickFolder.launch(null)
                        } catch (_: ActivityNotFoundException) {
                            // Pas de sélecteur de dossiers sur cet appareil : le partage reste possible.
                            onShare(withPois, withStays)
                        }
                    },
                ) { Text("Enregistrer", style = BifurkType.label) }
            } else if (state == JourneyExportState.Saved) {
                TextButton(onClick = onClose) { Text("Fermer", style = BifurkType.label) }
            }
        },
        dismissButton = {
            if (state != JourneyExportState.Saved) {
                Row {
                    TextButton(onClick = onClose) { Text("Annuler", style = BifurkType.label) }
                    if (ready) TextButton(onClick = { onShare(withPois, withStays) }) { Text("Partager", style = BifurkType.label) }
                }
            }
        },
    )
}
