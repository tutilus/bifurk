package fr.bifurk.ui.planning

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.OutlinedButton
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
import fr.bifurk.model.Journey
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

    /** Choix du voyage d'un trajet. */
    data class Assign(val trip: Trip) : TripDialog

    /** @property trip trajet à mettre dans le nouveau voyage. */
    data class NewJourney(val trip: Trip? = null) : TripDialog
    data class RenameJourney(val journey: Journey) : TripDialog
    data class DeleteJourney(val journey: Journey) : TripDialog
    data class ExportJourney(val journey: Journey) : TripDialog

    /** Le trajet en cours, non enregistré, va être remplacé. */
    data class Replace(val action: () -> Unit) : TripDialog
}

/** « Départ → Arrivée », avec le nombre d'étapes entre les deux. */
internal fun describe(places: List<Place>): String {
    val steps = places.size - 2
    val via = if (steps > 0) ", $steps\u00A0étape${if (steps > 1) "s" else ""}" else ""
    return "${places.first().title} → ${places.last().title}$via"
}

/** « 3 trajets · 14 h 20 · 210 km · D+ 2300 m », et ce qui manque aux sommes. */
internal fun describe(journey: Journey): String {
    val count = journey.trips.size
    if (count == 0) return "Aucun trajet"
    val t = journey.totals
    val trips = "$count\u00A0trajet${if (count > 1) "s" else ""}"
    if (t.missing == count) return "$trips · pas encore calculé${if (count > 1) "s" else ""}"
    val missing = if (t.missing > 0) " · sans compter ${t.missing}\u00A0non calculé${if (t.missing > 1) "s" else ""}" else ""
    return "$trips · ${formatDuration(t.durationS)} · ${formatDistance(t.distanceM)} · D+\u00A0${formatElevation(t.ascentM)}$missing"
}

/** Trajet en cours, à enregistrer, voyages et trajets déjà enregistrés. Partage le ViewModel de la carte. */
@Composable
fun TripsScreen(
    onBack: () -> Unit,
    viewModel: PlanningViewModel = hiltViewModel(),
    journeysViewModel: JourneysViewModel = hiltViewModel(),
) {
    val journeys by journeysViewModel.journeys.collectAsStateWithLifecycle()
    val (archived, active) = journeys.partition { it.archived }
    // Un seul voyage ouvert à la fois, pour garder une liste courte.
    var openJourney by rememberSaveable { mutableStateOf<Long?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val c = BifurkTheme.colors
    var dialog by remember { mutableStateOf<TripDialog?>(null) }
    val pickGpx = rememberGpxPicker {
        viewModel.importGpx(it)
        onBack()
    }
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
            item(key = "import") {
                OutlinedButton(onClick = pickGpx, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Importer un fichier GPX", style = BifurkType.label)
                }
            }

            fun tripRow(trip: Trip, journey: Journey?) = item(key = "trip-${trip.id}") {
                val rank = journey?.trips?.indexOf(trip)
                TripRow(
                    trip = trip,
                    number = rank?.plus(1),
                    onOpen = { leaveCurrent { viewModel.openTrip(trip) } },
                    actions = buildList {
                        add("Renommer" to { dialog = TripDialog.Rename(trip) })
                        if (rank != null && rank > 0) add("Avancer" to { journeysViewModel.move(trip.id, -1) })
                        if (rank != null && rank < journey.trips.lastIndex) add("Reculer" to { journeysViewModel.move(trip.id, 1) })
                        add((if (journey == null) "Mettre dans un voyage…" else "Changer de voyage…") to { dialog = TripDialog.Assign(trip) })
                        add("Supprimer" to { dialog = TripDialog.Delete(trip) })
                    },
                )
            }

            fun journeyRows(list: List<Journey>) = list.forEach { journey ->
                val open = openJourney == journey.id
                item(key = "journey-${journey.id}") {
                    JourneyRow(
                        journey = journey,
                        open = open,
                        onToggle = { openJourney = journey.id.takeIf { !open } },
                        actions = listOfNotNull(
                            "Renommer" to { dialog = TripDialog.RenameJourney(journey) },
                            if (journey.trips.isEmpty()) {
                                null
                            } else {
                                "Exporter en GPX" to {
                                    journeysViewModel.prepareExport()
                                    dialog = TripDialog.ExportJourney(journey)
                                }
                            },
                            (if (journey.archived) "Désarchiver" else "Archiver") to { journeysViewModel.setArchived(journey.id, !journey.archived) },
                            "Supprimer" to { dialog = TripDialog.DeleteJourney(journey) },
                        ),
                    )
                }
                if (open) journey.trips.forEach { tripRow(it, journey) }
            }

            item(key = "journeys") {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Voyages", style = BifurkType.title, color = c.ink, modifier = Modifier.weight(1f))
                    TextButton(onClick = { dialog = TripDialog.NewJourney() }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Nouveau voyage", style = BifurkType.label)
                    }
                }
            }
            if (active.isEmpty()) {
                item(key = "no-journey") {
                    Text("Un voyage regroupe plusieurs trajets, par exemple un par jour.", style = BifurkType.body, color = c.inkMuted)
                }
            }
            journeyRows(active)
            if (archived.isNotEmpty()) {
                item(key = "archived") {
                    TextButton(onClick = { showArchived = !showArchived }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(
                            if (showArchived) "Masquer les voyages archivés" else "Voyages archivés (${archived.size})",
                            style = BifurkType.label,
                        )
                    }
                }
                if (showArchived) journeyRows(archived)
            }
            item(key = "title") {
                Text("Trajets hors voyage", style = BifurkType.title, color = c.ink, modifier = Modifier.padding(top = 8.dp))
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
            val alone = state.trips.filter { it.journeyId == null }
            if (alone.isEmpty() && state.trips.isNotEmpty()) {
                item(key = "all-in-journeys") {
                    Text("Tous vos trajets sont dans un voyage.", style = BifurkType.body, color = c.inkMuted)
                }
            }
            alone.forEach { tripRow(it, null) }
        }
    }

    val close = { dialog = null }
    when (val d = dialog) {
        null -> Unit
        TripDialog.Save -> NameDialog(
            title = "Enregistrer le trajet",
            initial = state.suggestedName,
            onConfirm = viewModel::saveTrip,
            onClose = close,
        )
        is TripDialog.Rename -> NameDialog("Renommer le trajet", d.trip.name, { viewModel.renameTrip(d.trip.id, it) }, close)
        is TripDialog.Delete -> ConfirmDialog(
            "Supprimer « ${d.trip.name} » ?", "Cette action est définitive.", "Supprimer", { viewModel.deleteTrip(d.trip.id) }, close,
        )
        is TripDialog.Assign -> JourneyChoiceDialog(
            trip = d.trip,
            journeys = active,
            onChoose = { journeysViewModel.assign(d.trip.id, it) },
            onNew = { dialog = TripDialog.NewJourney(d.trip) },
            onClose = close,
        )
        is TripDialog.NewJourney -> NameDialog("Nouveau voyage", "", { journeysViewModel.create(it, d.trip?.id) }, close)
        is TripDialog.RenameJourney ->
            NameDialog("Renommer le voyage", d.journey.name, { journeysViewModel.rename(d.journey.id, it) }, close)
        is TripDialog.ExportJourney -> {
            val export by journeysViewModel.export.collectAsStateWithLifecycle()
            val canAddPois by journeysViewModel.canAddPois.collectAsStateWithLifecycle()
            JourneyExportDialog(
                journey = d.journey,
                state = export,
                canAddPois = canAddPois,
                onSave = { folder, withPois -> journeysViewModel.saveGpx(d.journey, folder, withPois) },
                onShare = { journeysViewModel.shareGpx(d.journey, it) },
                onShareFailed = journeysViewModel::shareFailed,
                onClose = {
                    close()
                    journeysViewModel.closeExport()
                },
            )
        }
        is TripDialog.DeleteJourney -> DeleteJourneyDialog(d.journey, { journeysViewModel.delete(d.journey.id, it) }, close)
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
private fun TripRow(trip: Trip, number: Int?, onOpen: () -> Unit, actions: List<Pair<String, () -> Unit>>) {
    val c = BifurkTheme.colors
    Row(
        Modifier
            .padding(start = if (number == null) 0.dp else 16.dp)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(c.surfaceRaised)
            .border(1.dp, c.line, MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = "Ouvrir", onClick = onOpen)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(if (number == null) trip.name else "$number. ${trip.name}", style = BifurkType.subtitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(describe(trip.places) + if (trip.imported) " · tracé importé" else "", style = BifurkType.bodySm, color = c.inkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            trip.summary?.let { s ->
                val ascent = s.ascentM?.let { " · D+\u00A0${formatElevation(it)}" }.orEmpty()
                Text("${formatDuration(s.durationS)} · ${formatDistance(s.distanceM)}$ascent", style = BifurkType.bodySm, color = c.ink)
            }
        }
        ActionsMenu(trip.name, actions)
    }
}

@Composable
private fun JourneyRow(journey: Journey, open: Boolean, onToggle: () -> Unit, actions: List<Pair<String, () -> Unit>>) {
    val c = BifurkTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(c.surfaceRaised)
            .border(1.dp, c.lineStrong, MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = if (open) "Masquer les trajets" else "Voir les trajets", onClick = onToggle)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(journey.name, style = BifurkType.subtitle, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(describe(journey), style = BifurkType.bodySm, color = c.ink)
        }
        Icon(if (open) BifurkIcons.ChevronUp else BifurkIcons.ChevronDown, contentDescription = null, tint = c.inkMuted)
        ActionsMenu(journey.name, actions)
    }
}

@Composable
private fun ActionsMenu(name: String, actions: List<Pair<String, () -> Unit>>) {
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
                Text("Voulez-vous garder $trips ? Gardés, ils passent dans « Trajets hors voyage ».", style = BifurkType.body)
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
