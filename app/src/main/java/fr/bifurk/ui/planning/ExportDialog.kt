package fr.bifurk.ui.planning

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import fr.bifurk.gpx.GpxFormat
import fr.bifurk.gpx.GpxOptions
import fr.bifurk.gpx.gpxFileName
import fr.bifurk.model.Poi
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

private const val GPX_MIME = "application/gpx+xml"

/** Au-delà, l'export propose d'alléger le tracé à ce nombre de points. */
internal const val LIGHT_POINTS = 2_000

/** Export GPX de la variante sélectionnée : contenu du fichier, puis enregistrement ou partage. */
@Composable
internal fun ExportDialog(
    name: String,
    pointCount: Int,
    pois: List<Poi>,
    hasStays: Boolean,
    export: ExportState,
    onSave: (String, GpxOptions, List<Poi>) -> Unit,
    onShare: (GpxOptions, List<Poi>) -> Unit,
    onShareFailed: () -> Unit,
    onClose: () -> Unit,
) {
    val c = BifurkTheme.colors
    val context = LocalContext.current
    var format by rememberSaveable { mutableStateOf(GpxFormat.TRACK) }
    var stops by rememberSaveable { mutableStateOf(true) }
    var withPois by rememberSaveable { mutableStateOf(false) }
    var stays by rememberSaveable { mutableStateOf(false) }
    val exportedPois = if (withPois) pois else emptyList()
    var light by rememberSaveable { mutableStateOf(false) }
    val options = GpxOptions(format, stops, if (light && pointCount > LIGHT_POINTS) LIGHT_POINTS else null, stays)
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(GPX_MIME)) { uri ->
        if (uri != null) onSave(uri.toString(), options, exportedPois)
    }
    LaunchedEffect(export) {
        if (export is ExportState.ReadyToShare) {
            if (context.shareGpx(listOf(export.uri))) onClose() else onShareFailed()
        }
    }

    if (export == ExportState.Saved) {
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("Fichier enregistré", style = BifurkType.title) },
            text = { Text(name, style = BifurkType.body) },
            confirmButton = { TextButton(onClick = onClose) { Text("Fermer", style = BifurkType.label) } },
        )
        return
    }
    val ready = export == ExportState.Idle || export is ExportState.Failed
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Exporter en GPX", style = BifurkType.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, style = BifurkType.body, color = c.ink)
                Column(Modifier.selectableGroup()) {
                    FormatRow("Trace", "Convient à la plupart des compteurs.", format == GpxFormat.TRACK) { format = GpxFormat.TRACK }
                    FormatRow("Itinéraire", "À essayer si le compteur ne lit pas la trace.", format == GpxFormat.ROUTE) { format = GpxFormat.ROUTE }
                }
                CheckRow("Ajouter le départ, les étapes et l'arrivée", stops) { stops = it }
                if (hasStays) CheckRow("Ajouter les logements et bivouacs. Même sans cela, le tracé y mène.", stays) { stays = it }
                if (pois.isNotEmpty()) {
                    CheckRow("Ajouter les points d'intérêt affichés (${pois.size})", withPois) { withPois = it }
                }
                if (pointCount > LIGHT_POINTS) {
                    CheckRow("Alléger : $LIGHT_POINTS points au lieu de $pointCount", light) { light = it }
                }
                if (export is ExportState.Failed) Text(export.message, style = BifurkType.bodySm, color = c.brique)
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    try {
                        create.launch(gpxFileName(name))
                    } catch (_: ActivityNotFoundException) {
                        // Pas de sélecteur de fichiers sur cet appareil : le partage reste possible.
                        onShare(options, exportedPois)
                    }
                },
                enabled = ready,
            ) { Text("Enregistrer", style = BifurkType.label) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onClose) { Text("Annuler", style = BifurkType.label) }
                TextButton(onClick = { onShare(options, exportedPois) }, enabled = ready) { Text("Partager", style = BifurkType.label) }
            }
        },
    )
}

@Composable
private fun FormatRow(label: String, detail: String, selected: Boolean, onSelect: () -> Unit) {
    val c = BifurkTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected = selected, onClick = null)
        Column {
            Text(label, style = BifurkType.body, color = c.ink)
            Text(detail, style = BifurkType.bodySm, color = c.inkMuted)
        }
    }
}

@Composable
internal fun CheckRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label, style = BifurkType.body, color = BifurkTheme.colors.ink)
    }
}

internal fun Context.shareGpx(addresses: List<String>): Boolean {
    val uris = addresses.map(Uri::parse)
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }
    send.setType(GPX_MIME)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Le sélecteur transmet l'autorisation de lecture par le ClipData.
    send.clipData = ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    return try {
        startActivity(Intent.createChooser(send, if (uris.size > 1) "Partager les fichiers GPX" else "Partager le fichier GPX"))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
