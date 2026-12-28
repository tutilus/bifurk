package fr.bifurk.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.bifurk.model.Journey
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

private sealed interface JourneyListDialog {
    data class Rename(val journey: Journey) : JourneyListDialog
    data class Note(val journey: Journey) : JourneyListDialog
    data class Delete(val journey: Journey) : JourneyListDialog
    data class Export(val journey: Journey) : JourneyListDialog
}

/** Voyages en cours, puis archivés. */
@Composable
fun JourneysScreen(onOpen: (Long) -> Unit, onNew: () -> Unit, viewModel: JourneysViewModel = hiltViewModel()) {
    val journeys by viewModel.journeys.collectAsStateWithLifecycle()
    val (archived, active) = journeys.partition { it.archived }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<JourneyListDialog?>(null) }
    val c = BifurkTheme.colors

    Column(Modifier.fillMaxSize().background(c.surface).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Text("Voyages", style = BifurkType.titleLg, color = c.ink, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            fun rows(list: List<Journey>) = items(list, key = { it.id }) { journey ->
                JourneyRow(
                    journey = journey,
                    onOpen = { onOpen(journey.id) },
                    actions = listOfNotNull(
                        "Renommer" to { dialog = JourneyListDialog.Rename(journey) },
                        "Remarque…" to { dialog = JourneyListDialog.Note(journey) },
                        ("Exporter en GPX" to { viewModel.prepareExport(); dialog = JourneyListDialog.Export(journey) }).takeIf { journey.trips.isNotEmpty() },
                        (if (journey.archived) "Désarchiver" else "Archiver") to { viewModel.setArchived(journey.id, !journey.archived) },
                        "Supprimer" to { dialog = JourneyListDialog.Delete(journey) },
                    ),
                )
            }
            if (active.isEmpty()) {
                item(key = "none") {
                    Text("Un voyage va d'un lieu à un autre, découpé en étapes selon la distance par jour. Une balade revient à son départ.", style = BifurkType.body, color = c.inkMuted)
                }
            }
            rows(active)
            if (archived.isNotEmpty()) {
                item(key = "archived") {
                    TextButton(onClick = { showArchived = !showArchived }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(if (showArchived) "Masquer les voyages archivés" else "Voyages archivés (${archived.size})", style = BifurkType.label)
                    }
                }
                if (showArchived) rows(archived)
            }
        }
        Button(onClick = onNew, modifier = Modifier.padding(16.dp).fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(BifurkIcons.Add, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
            Text("Créer un voyage ou une balade", style = BifurkType.label)
        }
    }

    val close = { dialog = null }
    when (val d = dialog) {
        null -> Unit
        is JourneyListDialog.Rename -> NameDialog("Renommer le voyage", d.journey.name, { viewModel.rename(d.journey.id, it) }, close)
        is JourneyListDialog.Note -> NoteDialog(d.journey.name, d.journey.note, { viewModel.setNote(d.journey.id, it) }, close)
        is JourneyListDialog.Delete -> DeleteJourneyDialog(d.journey, { viewModel.delete(d.journey.id, it) }, close)
        is JourneyListDialog.Export -> {
            val export by viewModel.export.collectAsStateWithLifecycle()
            val canAddPois by viewModel.canAddPois.collectAsStateWithLifecycle()
            JourneyExportDialog(
                journey = d.journey,
                state = export,
                canAddPois = canAddPois,
                onSave = { folder, withPois, withStays -> viewModel.saveGpx(d.journey, folder, withPois, withStays) },
                onShare = { withPois, withStays -> viewModel.shareGpx(d.journey, withPois, withStays) },
                onShareFailed = viewModel::shareFailed,
                onClose = {
                    close()
                    viewModel.closeExport()
                },
            )
        }
    }
}

@Composable
private fun JourneyRow(journey: Journey, onOpen: () -> Unit, actions: List<Pair<String, () -> Unit>>) {
    val c = BifurkTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(c.surfaceRaised)
            .border(1.dp, c.lineStrong, MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = "Ouvrir", onClick = onOpen)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(journey.name, style = BifurkType.subtitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text((if (journey.loop) "Balade · " else "") + describe(journey), style = BifurkType.bodySm, color = c.ink)
            NoteText(journey.note)
        }
        ActionsMenu(journey.name, actions)
    }
}

/** Demande ce que deviennent les trajets du voyage ; `true` pour les supprimer aussi. */
@Composable
private fun DeleteJourneyDialog(journey: Journey, onDelete: (Boolean) -> Unit, onClose: () -> Unit) {
    val count = journey.trips.size
    if (count == 0) {
        ConfirmDialog("Supprimer « ${journey.name} » ?", "Ce voyage ne contient aucun trajet.", "Supprimer", { onDelete(false) }, onClose)
        return
    }
    val c = BifurkTheme.colors
    val trips = if (count > 1) "ses $count trajets" else "son trajet"
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Supprimer « ${journey.name} » ?", style = BifurkType.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Voulez-vous garder $trips ? Gardés, ils passent dans l'onglet « Trajets », parmi les conservés.", style = BifurkType.body)
                Button(onClick = { onClose(); onDelete(false) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Garder $trips", style = BifurkType.label)
                }
                OutlinedButton(onClick = { onClose(); onDelete(true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Supprimer aussi $trips", style = BifurkType.label, color = c.brique)
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Annuler", style = BifurkType.label) } },
    )
}
