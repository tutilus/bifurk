package fr.bifurk.ui.planning

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.bifurk.ui.theme.BifurkType

/**
 * Import d'un fichier GPX, par-dessus l'écran affiché.
 *
 * @param incoming fichier ouvert depuis une autre application ; [onTaken] : il est pris en charge.
 */
@Composable
fun ImportHost(incoming: String?, onTaken: () -> Unit, viewModel: PlanningViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(incoming) {
        if (incoming != null) {
            viewModel.importGpx(incoming)
            onTaken()
        }
    }
    when (val s = state.importing) {
        ImportState.Idle -> Unit
        ImportState.Reading -> AlertDialog(
            onDismissRequest = viewModel::closeImport,
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    Text("Lecture du fichier…", style = BifurkType.body)
                }
            },
            confirmButton = { TextButton(onClick = viewModel::closeImport) { Text("Annuler", style = BifurkType.label) } },
        )
        is ImportState.Confirm -> ConfirmDialog(
            "Abandonner le trajet en cours ?",
            "Il n'est pas enregistré. Le tracé importé va le remplacer.",
            "Abandonner",
            { viewModel.confirmImport(s) },
            viewModel::closeImport,
        )
        is ImportState.Message -> AlertDialog(
            onDismissRequest = viewModel::closeImport,
            title = { Text(s.title, style = BifurkType.title) },
            text = { Text(s.text, style = BifurkType.body) },
            confirmButton = { TextButton(onClick = viewModel::closeImport) { Text("Fermer", style = BifurkType.label) } },
        )
    }
}

/** Sélecteur de fichiers d'Android. Tous les types : beaucoup d'applications n'annoncent pas le leur pour un GPX. */
@Composable
internal fun rememberGpxPicker(onPicked: (String) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { onPicked(it.toString()) } }
    return { launcher.launch(arrayOf("*/*")) }
}

@Composable
internal fun RecalculateDialog(onConfirm: () -> Unit, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text("Recalculer avec Bifurk ?", style = BifurkType.title) },
    text = {
        Text(
            "Bifurk garde jusqu'à ${Stops.MAX} points du tracé et calcule ses variantes entre eux : vous pourrez modifier le trajet et " +
                "voir les types de voie. Le parcours peut s'écarter du fichier. Le tracé importé reste proposé à côté, pour comparer.",
            style = BifurkType.body,
        )
    },
    confirmButton = { TextButton(onClick = { onClose(); onConfirm() }) { Text("Recalculer", style = BifurkType.label) } },
    dismissButton = { TextButton(onClick = onClose) { Text("Annuler", style = BifurkType.label) } },
)
