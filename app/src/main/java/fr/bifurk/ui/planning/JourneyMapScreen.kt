package fr.bifurk.ui.planning

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.bifurk.model.Journey
import fr.bifurk.model.LatLon
import fr.bifurk.model.StopKind
import fr.bifurk.data.trips.isUnnamed
import fr.bifurk.model.Place
import fr.bifurk.model.Trip
import fr.bifurk.ui.format.formatDistance
import fr.bifurk.ui.format.formatDuration
import fr.bifurk.ui.format.formatElevation
import fr.bifurk.ui.map.BifurkMap
import fr.bifurk.ui.map.OtherRoute
import fr.bifurk.ui.map.RouteLine
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType
import kotlin.math.roundToInt

private sealed interface JourneyDialog {
    data object Rename : JourneyDialog
    data object Note : JourneyDialog
    data class StageNote(val trip: Trip) : JourneyDialog
    data object AddStage : JourneyDialog

    /** Arrêt touché. @property marker son identifiant dans [JourneyMapState.markers]. */
    data class Stop(val marker: Long) : JourneyDialog

    /** Endroit du tracé touché longuement. */
    data class Spot(val position: LatLon) : JourneyDialog
    data class RenameStage(val trip: Trip) : JourneyDialog
    data class RenameStop(val marker: Long) : JourneyDialog
    data object AllowNames : JourneyDialog
}

/**
 * Voyage entier : ses étapes se suivent en deux teintes alternées, chacune avec son numéro. En toucher une sur la carte
 * l'ouvre ; dans la liste, la met en avant. Glisser un arrêt change les deux étapes qu'il sépare.
 *
 * @param onSplit découpe autrement ce voyage ;
 * @param onOpenStage l'étape choisie, ou une nouvelle, est affichée sur l'écran principal.
 */
@Composable
fun JourneyMapScreen(
    journeyId: Long,
    tilesAllowed: Boolean,
    onBack: () -> Unit,
    onSplit: (Journey) -> Unit,
    onOpenStage: () -> Unit,
    viewModel: JourneyMapViewModel = hiltViewModel(),
    planningViewModel: PlanningViewModel = hiltViewModel(),
    journeysViewModel: JourneysViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val planning by planningViewModel.state.collectAsStateWithLifecycle()
    val c = BifurkTheme.colors
    val density = LocalDensity.current
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    var sheetHeight by remember { mutableStateOf(0.dp) }
    var dialog by remember { mutableStateOf<JourneyDialog?>(null) }
    LaunchedEffect(journeyId) { viewModel.open(journeyId) }
    val namesAllowed by journeysViewModel.stopNamesAllowed.collectAsStateWithLifecycle()
    var staying by remember { mutableStateOf<Long?>(null) }
    staying?.let { marker ->
        val stop = state.around(marker)?.first
        if (stop != null) {
            StayScreen(stop.places.last(), state.paths[stop.id], tilesAllowed, onChoose = { staying = null; viewModel.setStop(marker, it) }, onClose = { staying = null })
            return
        }
    }
    BackHandler(onBack = onBack)
    BackHandler(enabled = state.selected != null) { viewModel.clearSelection() }

    val trips = state.trips
    fun openStage(id: Long?) {
        // L'étape déjà affichée garde ses changements pas encore enregistrés.
        if (id != null && id == planning.tripId && planning.unsaved) return onOpenStage()
        trips.find { it.id == id }?.let {
            planningViewModel.openTrip(it)
            onOpenStage()
        }
    }

    fun tint(index: Int): Color = if (index % 2 == 0) c.sapin else c.riviere
    // Sans étape choisie, toutes sont en couleur ; sinon, celle-là seule.
    val selected = state.selected?.takeIf { it in state.paths }
    val lines = remember(state.paths, selected, trips, c) {
        trips.mapIndexedNotNull { i, trip -> state.paths[trip.id]?.takeIf { selected == null || selected == trip.id }?.let { RouteLine(it.positions, tint(i)) } }
    }
    val others = remember(state.paths, selected) {
        if (selected == null) emptyList() else state.paths.filterKeys { it != selected }.map { (id, path) -> OtherRoute(id.toString(), path.positions) }
    }
    val markers = remember(trips, state.paths, state.moving) { state.markers }
    val gaps = remember(trips) { state.gaps }

    Box(Modifier.fillMaxSize()) {
        BifurkMap(
            tilesAllowed = tilesAllowed,
            markers = markers,
            markersMovable = !state.busy,
            markersRevision = state.revision,
            onMarkerMoved = viewModel::moveStop,
            onMarkerTap = { if (state.around(it) != null) dialog = JourneyDialog.Stop(it) },
            onRoutePull = if (state.busy) null else ({ from, to -> if (from == to) dialog = JourneyDialog.Spot(from) else viewModel.pull(from, to) }),
            route = lines,
            otherRoutes = others,
            links = gaps,
            onRouteTap = { openStage(it.toLong()) },
            onSelectedRouteTap = { openStage(state.nearest(it)) },
            onEmptyTap = viewModel::clearSelection,
            topInset = safe.calculateTopPadding(),
            bottomInset = sheetHeight,
            framePadding = PaddingValues(start = 40.dp, end = 88.dp, top = safe.calculateTopPadding() + 32.dp, bottom = sheetHeight + 32.dp),
            modifier = Modifier.fillMaxSize(),
        )
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .padding(start = 12.dp, top = safe.calculateTopPadding() + 8.dp)
                .size(48.dp)
                .background(c.surfaceRaised, MaterialTheme.shapes.medium)
                .border(1.dp, c.line, MaterialTheme.shapes.medium),
        ) { Icon(BifurkIcons.Back, contentDescription = "Retour", tint = c.ink) }

        val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.45f).dp)
                .onSizeChanged { sheetHeight = with(density) { it.height.toDp() } }
                .background(c.surfaceRaised, shape)
                .border(1.dp, c.line, shape)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.journey?.let { journey ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(journey.name, style = BifurkType.title, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(describe(journey), style = BifurkType.bodySm, color = c.inkMuted)
                        NoteText(journey.note)
                    }
                    ActionsMenu(
                        journey.name,
                        listOfNotNull(
                            ("Redécouper…" to { onSplit(journey) }).takeIf { trips.isNotEmpty() && trips.none { it.imported } },
                            (if (trips.isEmpty()) "Ajouter une étape…" else "Prolonger…") to { dialog = JourneyDialog.AddStage },
                            ("Nommer les arrêts" to { if (namesAllowed) viewModel.nameStops() else dialog = JourneyDialog.AllowNames })
                                .takeIf { trips.dropLast(1).any { it.places.last().isUnnamed } },
                            "Remarque…" to { dialog = JourneyDialog.Note },
                            "Renommer" to { dialog = JourneyDialog.Rename },
                        ),
                    )
                }
            }
            MoveStatus(state, onUndo = viewModel::undo)
            if (state.loading && trips.isNotEmpty()) Progress("Tracés prêts : ${state.paths.size} sur ${trips.size}")
            if (state.errors.isNotEmpty() && !state.loading) {
                state.errors.values.take(MAX_ERRORS).forEach { Text(it, style = BifurkType.bodySm, color = c.brique) }
                TextButton(onClick = { viewModel.open(journeyId) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Réessayer", style = BifurkType.label)
                }
            }
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(trips, key = { _, trip -> trip.id }) { i, trip ->
                    StageRow(
                        number = i + 1,
                        trip = trip,
                        tint = tint(i),
                        selected = trip.id == state.selected,
                        onClick = { viewModel.toggle(trip.id) },
                        actions = buildList {
                            add("Ouvrir" to { openStage(trip.id) })
                            add("Renommer" to { dialog = JourneyDialog.RenameStage(trip) })
                            add("Remarque…" to { dialog = JourneyDialog.StageNote(trip) })
                            if (i < trips.lastIndex) add("Où dormir ?" to { staying = i + 1L })
                            if (i > 0) add("Avancer" to { viewModel.forgetUndo(); journeysViewModel.move(trip.id, -1) })
                            if (i < trips.lastIndex) add("Reculer" to { viewModel.forgetUndo(); journeysViewModel.move(trip.id, 1) })
                            add("Retirer du voyage" to { viewModel.forgetUndo(); journeysViewModel.assign(trip.id, null) })
                        },
                    )
                }
                if (trips.isEmpty() && state.journey != null) {
                    item(key = "add") {
                        OutlinedButton(onClick = { dialog = JourneyDialog.AddStage }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text("Ajouter une étape", style = BifurkType.label)
                        }
                    }
                }
            }
        }
    }

    val close = { dialog = null }
    val journey = state.journey ?: return
    when (val d = dialog) {
        null -> Unit
        JourneyDialog.Rename -> NameDialog("Renommer le voyage", journey.name, { journeysViewModel.rename(journey.id, it) }, close)
        JourneyDialog.Note -> NoteDialog(journey.name, journey.note, { journeysViewModel.setNote(journey.id, it) }, close)
        is JourneyDialog.StageNote -> NoteDialog(d.trip.name, d.trip.note, { viewModel.forgetUndo(); planningViewModel.setTripNote(d.trip.id, it) }, close)
        is JourneyDialog.Stop -> state.around(d.marker)?.let { (before, _) ->
            val fixed = before.arrival == StopKind.FIXED
            ChoiceDialog(
                title = before.places.last().title,
                text = "Fin de l'étape ${d.marker}. Glissez l'arrêt le long du tracé pour couper ailleurs, ou à l'écart pour y faire passer le parcours. Un arrêt fixe reste si vous redécoupez.",
                choices = listOf(
                    "Où dormir ?" to { staying = d.marker },
                    "Renommer l'arrêt" to { dialog = JourneyDialog.RenameStop(d.marker) },
                    (if (fixed) "Ne plus fixer cet arrêt" else "Fixer cet arrêt") to { viewModel.setFixed(d.marker, !fixed) },
                    "Réunir les deux étapes" to { viewModel.removeStop(d.marker) },
                ),
                onClose = close,
            )
        }
        is JourneyDialog.Spot -> viewModel.locate(d.position)?.let { (index, at) ->
            ChoiceDialog(
                title = "Km ${(at / 1000).roundToInt()}, sur l'étape ${index + 1}",
                text = "Pour passer ailleurs, glissez le tracé sans lâcher.",
                choices = listOf(
                    "Couper l'étape ici" to { viewModel.cut(d.position) },
                    "Ouvrir l'étape ${index + 1}" to { openStage(trips.getOrNull(index)?.id) },
                ),
                onClose = close,
            )
        }
        JourneyDialog.AddStage -> AddStageDialog(
            from = trips.lastOrNull()?.places?.last()?.title,
            saved = planning.trips.filter { it.journeyId == null },
            onNew = {
                close()
                planningViewModel.newTrip(trips.lastOrNull()?.places?.last())
                onOpenStage()
            },
            onChoose = {
                close()
                viewModel.forgetUndo()
                journeysViewModel.assign(it.id, journey.id)
            },
            onClose = close,
        )
        is JourneyDialog.RenameStage -> NameDialog("Renommer l'étape", d.trip.name, { viewModel.forgetUndo(); planningViewModel.renameTrip(d.trip.id, it) }, close)
        is JourneyDialog.RenameStop -> state.around(d.marker)?.let { (before, _) ->
            NameDialog("Renommer l'arrêt", before.places.last().title, { viewModel.renameStop(d.marker, it) }, close)
        }
        JourneyDialog.AllowNames -> StopNamesDialog({ journeysViewModel.allowStopNames(viewModel::nameStops) }, close)
    }
}

private const val MAX_ERRORS = 2

/** Une question et ses réponses, une par ligne. */
@Composable
private fun ChoiceDialog(title: String, text: String, choices: List<Pair<String, () -> Unit>>, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title, style = BifurkType.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text, style = BifurkType.body)
                choices.forEach { (label, action) ->
                    OutlinedButton(onClick = { onClose(); action() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(label, style = BifurkType.label) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Fermer", style = BifurkType.label) } },
    )
}

/** Avancement, échec ou annulation du dernier arrêt déplacé. */
@Composable
private fun MoveStatus(state: JourneyMapState, onUndo: () -> Unit) {
    val c = BifurkTheme.colors
    when {
        state.busy -> Progress("Calcul des étapes…")
        state.message != null -> Text(state.message, style = BifurkType.bodySm, color = c.brique)
        state.undo.isNotEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${state.done} C'est enregistré.", style = BifurkType.bodySm, color = c.inkMuted, modifier = Modifier.weight(1f))
            TextButton(onClick = onUndo, modifier = Modifier.heightIn(min = 48.dp)) { Text("Annuler", style = BifurkType.label) }
        }
    }
}

@Composable
private fun Progress(text: String) {
    val c = BifurkTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CircularProgressIndicator(Modifier.size(16.dp), color = c.sapin, strokeWidth = 2.dp)
        Text(text, style = BifurkType.bodySm, color = c.inkMuted)
    }
}

/**
 * Nouvelle étape, ou trajet déjà enregistré hors de tout voyage.
 *
 * @param from lieu où finit la dernière étape, s'il y en a une : la nouvelle en repart.
 */
@Composable
private fun AddStageDialog(from: String?, saved: List<Trip>, onNew: () -> Unit, onChoose: (Trip) -> Unit, onClose: () -> Unit) {
    val c = BifurkTheme.colors
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Ajouter une étape", style = BifurkType.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onNew, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (from == null) "Tracer une étape" else "Tracer depuis $from", style = BifurkType.label)
                }
                if (saved.isNotEmpty()) {
                    Text("Ou un trajet enregistré :", style = BifurkType.bodySm, color = c.inkMuted)
                    saved.forEach { trip ->
                        TextButton(onClick = { onChoose(trip) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(trip.name, style = BifurkType.body, color = c.ink, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Annuler", style = BifurkType.label) } },
    )
}

@Composable
private fun StageRow(number: Int, trip: Trip, tint: Color, selected: Boolean, onClick: () -> Unit, actions: List<Pair<String, () -> Unit>>) {
    val c = BifurkTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(if (selected) c.sapinSoft else c.surfaceRaised)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StageNumber(number, tint)
        Column(Modifier.weight(1f)) {
            Text(trip.name, style = BifurkType.subtitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            trip.summary?.let { s ->
                val ascent = s.ascentM?.let { " · D+\u00A0${formatElevation(it)}" }.orEmpty()
                Text("${formatDuration(s.durationS)} · ${formatDistance(s.distanceM)}$ascent", style = BifurkType.bodySm, color = c.inkMuted)
            }
            StayLine(trip.places.last())
            NoteText(trip.note, maxLines = if (selected) Int.MAX_VALUE else 1)
        }
        ActionsMenu(trip.name, actions)
    }
}

/** Lieu où l'on dort à la fin de l'étape, s'il est choisi. */
@Composable
internal fun StayLine(place: Place) {
    val stay = place.stay ?: return
    val c = BifurkTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(stay.icon, contentDescription = null, tint = c.sapin, modifier = Modifier.size(18.dp))
        val text = listOf(place.title, place.detail).filter { it.isNotEmpty() }.joinToString(", ")
        Text(text, style = BifurkType.bodySm, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Rappel, sur l'écran principal, que le trajet affiché est une étape d'un voyage.
 *
 * @param trip étape enregistrée ; `null` pour une nouvelle.
 */
@Composable
internal fun StageBanner(journey: Journey, trip: Trip?, canSave: Boolean, onSave: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val c = BifurkTheme.colors
    val rank = journey.trips.indexOfFirst { it.id == trip?.id }
    Row(
        modifier
            .fillMaxWidth()
            .background(c.surfaceRaised, MaterialTheme.shapes.large)
            .border(1.dp, c.line, MaterialTheme.shapes.large)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(BifurkIcons.Back, contentDescription = "Retour au voyage", tint = c.ink)
        }
        Column(Modifier.weight(1f)) {
            Text(if (rank < 0) "Nouvelle étape" else "${rank + 1}. ${trip?.name}", style = BifurkType.subtitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(journey.name, style = BifurkType.bodySm, color = c.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            NoteText(trip?.note.orEmpty())
        }
        if (canSave) TextButton(onClick = onSave, modifier = Modifier.heightIn(min = 48.dp)) { Text("Enregistrer", style = BifurkType.label) }
    }
}
