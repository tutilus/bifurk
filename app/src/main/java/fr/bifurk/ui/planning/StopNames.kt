package fr.bifurk.ui.planning

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import fr.bifurk.ui.theme.BifurkType

/** Accord pour chercher la commune des arrêts d'un voyage. */
@Composable
internal fun StopNamesDialog(onAccept: () -> Unit, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    title = { Text("Nommer les arrêts ?", style = BifurkType.title) },
    text = {
        Text(
            "Bifurk peut donner à chaque arrêt le nom de sa commune. Pour cela, il envoie la position des arrêts, arrondie à 1\u00A0km environ, " +
                "au service Photon : elle indique à peu près où vous dormirez. Les lieux que vous avez choisis ne sont pas envoyés. " +
                "Vous pourrez changer d'avis dans les réglages.",
            style = BifurkType.body,
        )
    },
    confirmButton = { TextButton(onClick = { onClose(); onAccept() }) { Text("Accepter", style = BifurkType.label) } },
    dismissButton = { TextButton(onClick = onClose) { Text("Refuser", style = BifurkType.label) } },
)
