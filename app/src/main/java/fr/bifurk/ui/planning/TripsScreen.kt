package fr.bifurk.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import fr.bifurk.data.trips.TripStore
import fr.bifurk.data.trips.stageName
import fr.bifurk.model.Journey
import fr.bifurk.model.Place
import fr.bifurk.model.Trip
import fr.bifurk.ui.format.formatDistance
import fr.bifurk.ui.format.formatDuration
import fr.bifurk.ui.format.formatElevation
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType
import java.time.Instant
import java.time.ZoneId

private sealed interface TripDialog {
    data class Rename(val trip: Trip) : TripDialog
    data class Note(val trip: Trip) : TripDialog
    data class Delete(val trip: Trip) : TripDialog

    /** Choix du voyage d'un trajet. */
    data class Assign(val trip: Trip) : TripDialog
    data class NewJourney(val trip: Trip) : TripDialog
    data object ClearHistory : TripDialog
}

/** « Départ → Arrivée », avec le nombre d'étapes entre les deux. */
internal fun describe(places: List<Place>): String {
    val steps = places.size - 2
    val via = if (steps > 0) ", $steps\u00A0étape${if (steps > 1) "s" else ""}" else ""
    return "${places.first().title} → ${places.last().title}$via"
}

/** « 3 étapes · 14 h 20 · 210 km · D+ 2300 m », et ce qui manque aux sommes. */
internal fun describe(journey: Journey): String {
    val count = journey.trips.size
    if (count == 0) return "Aucune étape"
    val t = journey.totals
    val trips = "$count\u00A0étape${if (count > 1) "s" else ""}"
    if (t.missing == count) return "$trips · pas encore calculée${if (count > 1) "s" else ""}"
    val missing = if (t.missing > 0) " · sans compter ${t.missing}\u00A0non calculée${if (t.missing > 1) "s" else ""}" else ""
    return "$trips · ${formatDuration(t.durationS)} · ${formatDistance(t.distanceM)} · D+\u00A0${formatElevation(t.ascentM)}$missing"
}

/** Trajets de l'historique par ancienneté : aujourd'hui, les sept derniers jours, avant. */
internal fun byAge(trips: List<Trip>, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<Pair<String, List<Trip>>> {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    fun label(trip: Trip): String {
        val day = Instant.ofEpochMilli(trip.updatedAt).atZone(zone).toLocalDate()
        return when {
            !day.isBefore(today) -> "Aujourd'hui"
            day.isAfter(today.minusDays(7)) -> "Ces derniers jours"
            else -> "Plus ancien"
        }
    }
    return trips.sortedByDescending { it.updatedAt }.groupBy(::label).toList()
}

/**
 * Trajets conservés, puis historique. Partage le ViewModel de la carte.
 *
 * @param onOpen un trajet s'affiche sur la carte ;
 * @param onContinue un trajet devient la première étape d'un nouveau voyage.
 */
@Composable
fun TripsScreen(
    onOpen: () -> Unit,
    onContinue: (Trip) -> Unit,
    viewModel: PlanningViewModel = hiltViewModel(),
    journeysViewModel: JourneysViewModel = hiltViewModel(),
) {
    val journeys by journeysViewModel.journeys.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val c = BifurkTheme.colors
    var dialog by remember { mutableStateOf<TripDialog?>(null) }
    val pickGpx = rememberGpxPicker {
        viewModel.importGpx(it)
        onOpen()
    }
    val (pinned, history) = state.trips.filter { it.journeyId == null }.partition { it.pinned }

    Column(Modifier.fillMaxSize().background(c.surface).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.padding(start = 16.dp, top = 4.dp, end = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Trajets", style = BifurkType.titleLg, color = c.ink, modifier = Modifier.weight(1f))
            ActionsMenu(
                "Trajets",
                listOfNotNull(
                    "Importer un fichier GPX" to pickGpx,
                    ("Effacer l'historique" to { dialog = TripDialog.ClearHistory }).takeIf { history.isNotEmpty() },
                ),
            )
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            fun title(text: String) = item(key = "title-$text") {
                Text(text, style = BifurkType.title, color = c.ink, modifier = Modifier.padding(top = 8.dp))
            }
            fun row(trip: Trip) = item(key = trip.id) {
                TripRow(
                    trip = trip,
                    onOpen = {
                        viewModel.openTrip(trip)
                        onOpen()
                    },
                    onPin = { viewModel.setPinned(trip.id, !trip.pinned) },
                    actions = listOfNotNull(
                        "Renommer" to { dialog = TripDialog.Rename(trip) },
                        "Remarque…" to { dialog = TripDialog.Note(trip) },
                        ("Continuer en voyage" to { onContinue(trip) }).takeIf { !trip.imported },
                        "Mettre dans un voyage…" to { dialog = TripDialog.Assign(trip) },
                        "Supprimer" to { dialog = TripDialog.Delete(trip) },
                    ),
                )
            }
            if (pinned.isEmpty() && history.isEmpty()) {
                item(key = "empty") {
                    Text(
                        "Aucun trajet pour l'instant. Un trajet calculé sur la carte arrive ici quand vous l'exportez ou passez à un autre.",
                        style = BifurkType.body,
                        color = c.inkMuted,
                    )
                }
            }
            if (pinned.isNotEmpty()) title("Conservés")
            pinned.forEach { row(it) }
            byAge(history).forEach { (label, trips) ->
                title(label)
                trips.forEach { row(it) }
            }
            if (history.isNotEmpty()) {
                item(key = "limit") {
                    Text(
                        "L'historique reste sur ce téléphone. Il garde les ${TripStore.HISTORY} derniers trajets, en plus de ceux que vous conservez.",
                        style = BifurkType.bodySm,
                        color = c.inkMuted,
                    )
                }
            }
        }
    }

    val close = { dialog = null }
    when (val d = dialog) {
        null -> Unit
        is TripDialog.Rename -> NameDialog("Renommer le trajet", d.trip.name, { viewModel.renameTrip(d.trip.id, it) }, close)
        is TripDialog.Note -> NoteDialog(d.trip.name, d.trip.note, { viewModel.setTripNote(d.trip.id, it) }, close)
        is TripDialog.Delete -> ConfirmDialog(
            "Supprimer « ${d.trip.name} » ?", "Cette action est définitive.", "Supprimer", { viewModel.deleteTrip(d.trip.id) }, close,
        )
        is TripDialog.Assign -> JourneyChoiceDialog(
            trip = d.trip,
            journeys = journeys.filter { !it.archived },
            onChoose = { journeysViewModel.assign(d.trip.id, it) },
            onNew = { dialog = TripDialog.NewJourney(d.trip) },
            onClose = close,
        )
        is TripDialog.NewJourney -> NameDialog("Nouveau voyage", "", { journeysViewModel.create(it, d.trip.id) }, close)
        TripDialog.ClearHistory -> ConfirmDialog(
            "Effacer l'historique ?", "Les trajets conservés et les voyages restent. Cette action est définitive.", "Effacer", viewModel::clearHistory, close,
        )
    }
}

@Composable
private fun TripRow(trip: Trip, onOpen: () -> Unit, onPin: () -> Unit, actions: List<Pair<String, () -> Unit>>) {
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
            // Un nom proposé par Bifurk dit déjà le départ et l'arrivée.
            val route = describe(trip.places).takeIf { trip.name != stageName(trip.places) || trip.places.size > 2 }
            val text = listOfNotNull(route, "tracé importé".takeIf { trip.imported }).joinToString(" · ")
            if (text.isNotEmpty()) Text(text, style = BifurkType.bodySm, color = c.inkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            trip.summary?.let { s ->
                val ascent = s.ascentM?.let { " · D+\u00A0${formatElevation(it)}" }.orEmpty()
                Text("${formatDuration(s.durationS)} · ${formatDistance(s.distanceM)}$ascent", style = BifurkType.bodySm, color = c.ink)
            }
            NoteText(trip.note)
        }
        IconButton(onClick = onPin, modifier = Modifier.size(48.dp)) {
            Icon(
                BifurkIcons.Keep,
                contentDescription = if (trip.pinned) "Ne plus conserver « ${trip.name} »" else "Conserver « ${trip.name} »",
                tint = if (trip.pinned) c.sapin else c.inkMuted,
                modifier = Modifier.background(if (trip.pinned) c.sapinSoft else c.surfaceRaised, MaterialTheme.shapes.small).padding(6.dp),
            )
        }
        ActionsMenu(trip.name, actions)
    }
}

/** Remarque de l'utilisateur, coupée après [maxLines] lignes ; rien si elle est vide. */
@Composable
internal fun NoteText(note: String, maxLines: Int = 2) {
    if (note.isEmpty()) return
    Text("« $note »", style = BifurkType.bodySm, color = BifurkTheme.colors.inkMuted, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun ActionsMenu(name: String, actions: List<Pair<String, () -> Unit>>) {
    val c = BifurkTheme.colors
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.size(48.dp)) {
            Icon(BifurkIcons.More, contentDescription = "Actions pour « $name »", tint = c.inkMuted)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { (label, action) ->
                DropdownMenuItem(text = { Text(label, style = BifurkType.body) }, onClick = { open = false; action() })
            }
        }
    }
}

/** Voyages en cours, « aucun » et « nouveau » ; un appui choisit aussitôt. */
@Composable
private fun JourneyChoiceDialog(trip: Trip, journeys: List<Journey>, onChoose: (Long?) -> Unit, onNew: () -> Unit, onClose: () -> Unit) {
    val c = BifurkTheme.colors
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Voyage de « ${trip.name} »", style = BifurkType.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val choices = journeys.map { it.id to it.name } + if (trip.journeyId != null) listOf(null to "Aucun voyage") else emptyList()
                choices.forEach { (id, name) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(id == trip.journeyId, role = Role.RadioButton) { onClose(); onChoose(id) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = id == trip.journeyId, onClick = null)
                        Text(name, style = BifurkType.body, color = c.ink)
                    }
                }
                if (journeys.isEmpty()) Text("Aucun voyage en cours.", style = BifurkType.body, color = c.inkMuted)
            }
        },
        confirmButton = { TextButton(onClick = onNew) { Text("Nouveau voyage", style = BifurkType.label) } },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler", style = BifurkType.label) } },
    )
}

/** Remarque sur un voyage ou un trajet ; la vider l'efface. */
@Composable
internal fun NoteDialog(name: String, initial: String, onConfirm: (String) -> Unit, onClose: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Remarque sur « $name »", style = BifurkType.title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Remarque") },
                minLines = 3,
                maxLines = 8,
                textStyle = BifurkType.body,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onClose(); onConfirm(text) }) { Text("Enregistrer", style = BifurkType.label) } },
        dismissButton = { TextButton(onClick = onClose) { Text("Annuler", style = BifurkType.label) } },
    )
}

@Composable
internal fun NameDialog(title: String, initial: String, onConfirm: (String) -> Unit, onClose: () -> Unit) {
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
internal fun ConfirmDialog(title: String, text: String, action: String, onConfirm: () -> Unit, onClose: () -> Unit) {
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
