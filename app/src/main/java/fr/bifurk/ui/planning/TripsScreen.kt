package fr.bifurk.ui.planning

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.bifurk.model.Place
import fr.bifurk.model.Trip
import fr.bifurk.ui.format.formatDistance
import fr.bifurk.ui.format.formatDuration
import fr.bifurk.ui.format.formatElevation
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

private sealed interface TripDialog {
    data object Save : TripDialog
    data class Rename(val trip: Trip) : TripDialog
    data class Delete(val trip: Trip) : TripDialog

    /** Le trajet en cours, non enregistré, va être remplacé. */
    data class Replace(val action: () -> Unit) : TripDialog
}

/** « Départ → Arrivée », avec le nombre d'étapes entre les deux. */
internal fun describe(places: List<Place>): String {
    val steps = places.size - 2
    val via = if (steps > 0) ", $steps\u00A0étape${if (steps > 1) "s" else ""}" else ""
    return "${places.first().title} → ${places.last().title}$via"
}

/** Trajet en cours, à enregistrer, et trajets déjà enregistrés. Partage le ViewModel de la carte. */
@Composable
fun TripsScreen(onBack: () -> Unit, viewModel: PlanningViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val c = BifurkTheme.colors
    var dialog by remember { mutableStateOf<TripDialog?>(null) }
    BackHandler(onBack = onBack)

    fun leaveCurrent(action: () -> Unit) {
        val go = { action(); onBack() }
        if (state.unsaved) dialog = TripDialog.Replace(go) else go()
    }

    Column(Modifier.fillMaxSize().background(c.surface).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(BifurkIcons.Back, contentDescription = "Retour", tint = c.ink)
            }
            Text("Mes trajets", style = BifurkType.titleLg, color = c.ink)
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.stops.waypoints() != null) {
                item(key = "current") {
                    CurrentTripCard(
                        state = state,
                        onSave = { dialog = TripDialog.Save },
                        onUpdate = viewModel::updateTrip,
                        onNew = { leaveCurrent(viewModel::newTrip) },
                    )
                }
            }
            item(key = "title") {
                Text("Trajets enregistrés", style = BifurkType.title, color = c.ink, modifier = Modifier.padding(top = 8.dp))
            }
            if (state.trips.isEmpty()) {
                item(key = "empty") {
                    Text(
                        "Aucun trajet enregistré. Choisissez un départ et une arrivée sur la carte, puis revenez ici.",
                        style = BifurkType.body,
                        color = c.inkMuted,
                    )
                }
            }
            items(state.trips, key = { it.id }) { trip ->
                TripRow(
                    trip = trip,
                    onOpen = { leaveCurrent { viewModel.openTrip(trip) } },
                    onRename = { dialog = TripDialog.Rename(trip) },
                    onDelete = { dialog = TripDialog.Delete(trip) },
                )
            }
        }
    }

    val close = { dialog = null }
    when (val d = dialog) {
        null -> Unit
        TripDialog.Save -> NameDialog(
            title = "Enregistrer le trajet",
            initial = state.stops.items.mapNotNull { it.place }.let { "${it.first().title} – ${it.last().title}" },
            onConfirm = viewModel::saveTrip,
            onClose = close,
        )
        is TripDialog.Rename -> NameDialog("Renommer le trajet", d.trip.name, { viewModel.renameTrip(d.trip.id, it) }, close)
        is TripDialog.Delete -> ConfirmDialog(
            "Supprimer « ${d.trip.name} » ?", "Cette action est définitive.", "Supprimer", { viewModel.deleteTrip(d.trip.id) }, close,
        )
        is TripDialog.Replace -> ConfirmDialog(
            "Abandonner le trajet en cours ?", "Ses derniers changements ne sont pas enregistrés.", "Abandonner", d.action, close,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CurrentTripCard(state: PlanningUiState, onSave: () -> Unit, onUpdate: () -> Unit, onNew: () -> Unit) {
    val c = BifurkTheme.colors
    val opened = state.openedTrip
    Column(
        Modifier
            .fillMaxWidth()
            .background(c.surfaceRaised, MaterialTheme.shapes.medium)
            .border(1.dp, c.line, MaterialTheme.shapes.medium)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Trajet en cours", style = BifurkType.title, color = c.ink)
        Text(describe(state.stops.items.mapNotNull { it.place }), style = BifurkType.body, color = c.ink)
        if (opened != null) {
            Text(
                if (state.unsaved) "Modifié depuis l'enregistrement de « ${opened.name} »" else "Enregistré : « ${opened.name} »",
                style = BifurkType.bodySm,
                color = c.inkMuted,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.unsaved) {
                if (opened != null) {
                    Button(onClick = onUpdate, modifier = Modifier.heightIn(min = 48.dp)) { Text("Mettre à jour", style = BifurkType.label) }
                    OutlinedButton(onClick = onSave, modifier = Modifier.heightIn(min = 48.dp)) { Text("Enregistrer à part", style = BifurkType.label) }
                } else {
                    Button(onClick = onSave, modifier = Modifier.heightIn(min = 48.dp)) { Text("Enregistrer", style = BifurkType.label) }
                }
            }
            TextButton(onClick = onNew, modifier = Modifier.heightIn(min = 48.dp)) { Text("Nouveau trajet", style = BifurkType.label) }
        }
    }
}

@Composable
private fun TripRow(trip: Trip, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    val c = BifurkTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(c.surfaceRaised)
            .border(1.dp, c.line, MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = "Ouvrir", onClick = onOpen)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(trip.name, style = BifurkType.subtitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(describe(trip.places), style = BifurkType.bodySm, color = c.inkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            trip.summary?.let { s ->
                val ascent = s.ascentM?.let { " · D+\u00A0${formatElevation(it)}" }.orEmpty()
                Text("${formatDuration(s.durationS)} · ${formatDistance(s.distanceM)}$ascent", style = BifurkType.bodySm, color = c.ink)
            }
        }
        IconButton(onClick = onRename, modifier = Modifier.size(48.dp)) {
            Icon(BifurkIcons.Edit, contentDescription = "Renommer « ${trip.name} »", tint = c.inkMuted)
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
            Icon(BifurkIcons.Delete, contentDescription = "Supprimer « ${trip.name} »", tint = c.inkMuted)
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onConfirm: (String) -> Unit, onClose: () -> Unit) {
    // Nom proposé déjà sélectionné : le taper à nouveau le remplace.
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title, style = BifurkType.title) },
        text = {
            OutlinedTextField(
                value = field,
                onValueChange = { field = it },
                label = { Text("Nom") },
                singleLine = true,
                textStyle = BifurkType.body,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(onClick = { onClose(); onConfirm(field.text) }, enabled = field.text.isNotBlank()) { Text("Enregistrer", style = BifurkType.label) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler", style = BifurkType.label) } },
    )
}

@Composable
private fun ConfirmDialog(title: String, text: String, action: String, onConfirm: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title, style = BifurkType.title) },
        text = { Text(text, style = BifurkType.body) },
        confirmButton = {
            TextButton(onClick = { onClose(); onConfirm() }) { Text(action, style = BifurkType.label, color = BifurkTheme.colors.brique) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler", style = BifurkType.label) } },
    )
}
