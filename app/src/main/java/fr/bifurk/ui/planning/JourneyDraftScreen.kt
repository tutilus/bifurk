package fr.bifurk.ui.planning

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.bifurk.model.TripSummary
import fr.bifurk.ui.format.formatDistance
import fr.bifurk.ui.format.formatDuration
import fr.bifurk.ui.map.BifurkMap
import fr.bifurk.ui.map.OtherRoute
import fr.bifurk.ui.map.RouteLine
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType

private fun TripSummary.short() = "${formatDistance(distanceM)} · ${formatDuration(durationS)}"

/**
 * Création d'un voyage en trois temps : ses points, son chemin, ses étapes. Sert aussi à redécouper un voyage enregistré.
 *
 * @param onSaved le voyage est enregistré ; reçoit son identifiant.
 */
@Composable
fun JourneyDraftScreen(
    tilesAllowed: Boolean,
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    viewModel: JourneyDraftViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var leaving by remember { mutableStateOf(false) }
    if (leaving) {
        val (title, text) = if (state.journey == null) {
            "Abandonner ce voyage ?" to "Il n'est pas encore créé."
        } else {
            "Abandonner le découpage ?" to "Le voyage reste tel qu'il est enregistré."
        }
        ConfirmDialog(title, text, "Abandonner", onBack) { leaving = false }
    }
    fun back() {
        when {
            state.editing != null || state.picking != null -> viewModel.cancelPoint()
            state.step == DraftStep.STAGES -> viewModel.goTo(DraftStep.PATH)
            state.step == DraftStep.PATH && state.journey == null -> viewModel.goTo(DraftStep.POINTS)
            state.journey != null || state.stops.items.any { it.place != null } -> leaving = true
            else -> onBack()
        }
    }
    BackHandler(onBack = ::back)

    if (state.step == DraftStep.POINTS && state.picking == null) {
        PointsStep(state, viewModel, ::back)
    } else {
        MapStep(state, viewModel, tilesAllowed, ::back, onSaved)
    }
}

/** Départ, passages et arrivée. */
@Composable
private fun PointsStep(state: JourneyDraftState, viewModel: JourneyDraftViewModel, onBack: () -> Unit) {
    val c = BifurkTheme.colors
    val search by viewModel.search.state.collectAsStateWithLifecycle()
    // Refusée ou acceptée, on continue : la source de position explique un refus.
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { viewModel.useMyLocation() }
    Column(Modifier.fillMaxSize().background(c.surface).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val editing = state.editing
        if (editing != null) {
            SearchPanel(
                label = state.stops.label(editing),
                role = state.stops.role(editing),
                number = state.stops.number(editing),
                location = search.location,
                query = search.query,
                search = search.search,
                geocodingAllowed = search.allowed,
                onQueryChange = viewModel.search::onQueryChange,
                onSearchNow = viewModel.search::searchNow,
                onSelect = viewModel::choose,
                onBack = onBack,
                onEnableGeocoding = viewModel.search::enable,
                onMyLocation = { askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
                onPickOnMap = viewModel::pickOnMap,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            return@Column
        }
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(BifurkIcons.Back, contentDescription = "Retour", tint = c.ink) }
            Column(Modifier.weight(1f)) {
                Text("Nouveau voyage", style = BifurkType.titleLg, color = c.ink)
                Text("1 sur 3 : les points", style = BifurkType.bodySm, color = c.inkMuted)
            }
            state.bike?.let { BikePicker(state.bikes, it, viewModel::selectBike) }
        }
        Column(Modifier.weight(1f).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Où commence et où finit votre voyage ?", style = BifurkType.body, color = c.inkMuted)
            StopList(
                state.stops,
                viewModel::editPoint,
                viewModel::removePoint,
                viewModel::movePoint,
                Modifier.fillMaxWidth(),
            )
            TextButton(onClick = viewModel::addPoint, enabled = state.complete && state.stops.canAdd, modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(BifurkIcons.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Text("Passer par…", style = BifurkType.label, modifier = Modifier.padding(start = 8.dp))
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = { viewModel.goTo(DraftStep.PATH) }, enabled = state.complete, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Tracer le parcours", style = BifurkType.label)
            }
        }
    }
}

/** Chemin et étapes, sur la carte ; aussi le choix d'un point sur la carte. */
@Composable
private fun MapStep(state: JourneyDraftState, viewModel: JourneyDraftViewModel, tilesAllowed: Boolean, onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val c = BifurkTheme.colors
    val density = LocalDensity.current
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    var sheetHeight by remember { mutableStateOf(0.dp) }
    var barHeight by remember { mutableStateOf(0.dp) }
    val picking = state.picking
    val splitting = state.step == DraftStep.STAGES && picking == null
    var staying by remember { mutableStateOf<Int?>(null) }
    staying?.let { index ->
        val stop = state.stages.getOrNull(index)?.plan?.places?.last()
        if (stop != null) {
            StayScreen(stop, state.route?.path, tilesAllowed, onChoose = { staying = null; viewModel.setNight(index, it) }, onClose = { staying = null })
            return
        }
    }

    fun tint(index: Int): Color = if (index % 2 == 0) c.sapin else c.riviere
    val route = state.route
    val stages = state.stages
    val lines = remember(route, stages, splitting, c) {
        when {
            route == null -> emptyList()
            splitting && stages.isNotEmpty() -> stages.mapIndexed { i, s -> RouteLine(route.path.slice(s.plan.fromM, s.plan.toM), tint(i)) }
            else -> listOf(RouteLine(route.path.positions, c.sapin))
        }
    }
    val others = remember(state.routes, state.selected, splitting) {
        if (splitting) emptyList() else state.routes.filterKeys { it != state.selected }.map { (v, r) -> OtherRoute(v.id, r.path.positions) }
    }
    val markers = remember(state.stops, stages, splitting) { if (splitting) state.stageMarkers else state.pathMarkers }

    Box(Modifier.fillMaxSize()) {
        BifurkMap(
            tilesAllowed = tilesAllowed,
            markers = markers,
            markersMovable = picking == null && !state.saving,
            markersRevision = state.revision,
            route = lines,
            otherRoutes = others,
            onRouteTap = viewModel::select,
            onRoutePull = if (!splitting && picking == null && state.stops.canAdd) viewModel::pull else null,
            markerAfter = viewModel::pointAfter,
            onMarkerMoved = { id, position, tolerance ->
                if (splitting) viewModel.moveNight((id - JourneyDraftState.STOP).toInt(), position, tolerance) else viewModel.movePathPoint(id, position)
            },
            onMarkerTap = { if (splitting && state.upToDate) staying = (it - JourneyDraftState.STOP).toInt() },
            onCenterChange = viewModel::onMapMoved,
            topInset = safe.calculateTopPadding() + barHeight,
            bottomInset = sheetHeight,
            framePadding = PaddingValues(start = 40.dp, end = 64.dp, top = safe.calculateTopPadding() + barHeight + 32.dp, bottom = sheetHeight + 32.dp),
            modifier = Modifier.fillMaxSize(),
        )
        val top = Modifier
            .align(Alignment.TopCenter)
            .padding(top = safe.calculateTopPadding())
            .onSizeChanged { barHeight = with(density) { it.height.toDp() } }
            .padding(start = 12.dp, end = 12.dp, top = 8.dp)
        if (picking != null) {
            Reticle(Modifier.align(Alignment.Center))
            PickBanner(state.stops.label(picking), viewModel::confirmPick, viewModel::cancelPoint, top)
        } else {
            Row(
                top.fillMaxWidth().background(c.surfaceRaised, MaterialTheme.shapes.large).border(1.dp, c.line, MaterialTheme.shapes.large).padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(BifurkIcons.Back, contentDescription = "Retour", tint = c.ink) }
                Column(Modifier.weight(1f)) {
                    Text(if (splitting) "Découper en étapes" else "Ajuster le chemin", style = BifurkType.subtitle, color = c.ink)
                    Text(state.journey?.name ?: if (splitting) "3 sur 3" else "2 sur 3", style = BifurkType.bodySm, color = c.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!splitting) state.bike?.let { BikePicker(state.bikes, it, viewModel::selectBike) }
            }
            Sheet(if (splitting) 0.5f else 0.6f, { sheetHeight = it }) {
                RouteProblems(state, viewModel)
                if (splitting) StagesSheet(state, viewModel, ::tint, { staying = it }, onSaved) else PathSheet(state, viewModel, onSaved)
            }
        }
    }
}

@Composable
private fun BoxScope.Sheet(maxFraction: Float, onHeight: (Dp) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = BifurkTheme.colors
    val density = LocalDensity.current
    val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .heightIn(max = (LocalConfiguration.current.screenHeightDp * maxFraction).dp)
            .onSizeChanged { onHeight(with(density) { it.height.toDp() }) }
            .background(c.surfaceRaised, shape)
            .border(1.dp, c.line, shape)
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** Accord manquant, ou variante choisie impossible à calculer. */
@Composable
private fun RouteProblems(state: JourneyDraftState, viewModel: JourneyDraftViewModel) {
    val c = BifurkTheme.colors
    val failure = state.failures[state.selected]
    if (!state.routingAllowed) {
        Text("Le calcul envoie les points du voyage à votre serveur de routage.", style = BifurkType.body, color = c.ink)
        TextButton(onClick = viewModel::enableRouting, modifier = Modifier.heightIn(min = 48.dp)) { Text("Activer le calcul en ligne", style = BifurkType.label) }
    } else if (failure != null) {
        Text(failure, style = BifurkType.body, color = c.brique)
        TextButton(onClick = viewModel::retry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Réessayer", style = BifurkType.label) }
    }
}

@Composable
private fun PathSheet(state: JourneyDraftState, viewModel: JourneyDraftViewModel, onSaved: (Long) -> Unit) {
    val c = BifurkTheme.colors
    Text("Appui long sur le tracé, puis glissez-le pour passer ailleurs.", style = BifurkType.body, color = c.inkMuted)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        state.variants.forEach { variant ->
            val selected = variant == state.selected
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 68.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(if (selected) c.sapinSoft else c.surfaceRaised)
                    .border(1.dp, if (selected) c.sapin else c.lineStrong, MaterialTheme.shapes.medium)
                    .selectable(selected, role = Role.RadioButton) { viewModel.select(variant) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Text(variant.label, style = BifurkType.label, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val summary = state.routes[variant]?.summary
                when {
                    variant in state.computing -> Text("Calcul…", style = BifurkType.bodySm, color = c.inkMuted)
                    summary != null -> {
                        Text(formatDistance(summary.distanceM), style = BifurkType.bodySm, color = c.ink)
                        Text(formatDuration(summary.durationS), style = BifurkType.bodySm, color = c.inkMuted)
                    }
                    else -> Text("Indisponible", style = BifurkType.bodySm, color = c.inkMuted)
                }
            }
        }
    }
    val ready = state.route != null && state.selected !in state.computing && !state.saving
    Button(onClick = { viewModel.goTo(DraftStep.STAGES) }, enabled = ready, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text("Découper en étapes", style = BifurkType.label)
    }
    if (state.journey == null) {
        TextButton(onClick = { viewModel.save(onSaved) }, enabled = ready, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Créer sans découper", style = BifurkType.label)
        }
    }
}

@Composable
private fun ColumnScope.StagesSheet(state: JourneyDraftState, viewModel: JourneyDraftViewModel, tint: (Int) -> Color, onStay: (Int) -> Unit, onSaved: (Long) -> Unit) {
    val c = BifurkTheme.colors
    val stages = state.stages
    val step = JourneyDraftState.STEP_KM
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Par jour, environ", style = BifurkType.subtitle, color = c.ink)
            val total = state.route?.summary?.let { formatDistance(it.distanceM) }
            val text = when {
                state.selected in state.computing -> "Calcul du parcours…"
                total == null || stages.isEmpty() -> ""
                else -> "${stages.size}\u00A0étape${if (stages.size > 1) "s" else ""} · $total"
            }
            Text(text, style = BifurkType.bodySm, color = c.inkMuted)
        }
        Row(Modifier.border(1.dp, c.lineStrong, MaterialTheme.shapes.medium), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { viewModel.setKmPerDay(state.kmPerDay - step) }, enabled = state.kmPerDay > JourneyDraftState.KM_RANGE.first, modifier = Modifier.size(48.dp)) {
                Icon(BifurkIcons.Remove, contentDescription = "Moins de kilomètres par jour", tint = c.ink)
            }
            Text("${state.kmPerDay}\u00A0km", style = BifurkType.subtitle, color = c.ink, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 64.dp))
            IconButton(onClick = { viewModel.setKmPerDay(state.kmPerDay + step) }, enabled = state.kmPerDay < JourneyDraftState.KM_RANGE.last, modifier = Modifier.size(48.dp)) {
                Icon(BifurkIcons.Add, contentDescription = "Plus de kilomètres par jour", tint = c.ink)
            }
        }
    }
    HorizontalDivider(color = c.line)
    LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        itemsIndexed(stages) { i, stage ->
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StageNumber(i + 1, tint(i))
                val last = i == stages.lastIndex
                Column(Modifier.weight(1f).clickable(enabled = !last && state.upToDate, onClickLabel = "Choisir où dormir") { onStay(i) }) {
                    val places = stage.plan.places
                    Text("${places.first().title} → ${places.last().title}", style = BifurkType.subtitle, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(stage.summary.short(), style = BifurkType.bodySm, color = c.inkMuted)
                    StayLine(places.last())
                }
                if (i < stages.lastIndex) {
                    val fixed = state.stops.items.getOrNull(stage.plan.arrivalPoint ?: -1)?.id in state.nights
                    val name = stage.plan.places.last().title
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(MaterialTheme.shapes.medium)
                            .background(if (fixed) c.sapinSoft else c.surfaceRaised)
                            .toggleable(fixed, role = Role.Switch) { viewModel.toggleNight(i) }
                            .semantics { contentDescription = "Garder l'arrêt : $name" },
                        contentAlignment = Alignment.Center,
                    ) { Icon(if (fixed) BifurkIcons.Lock else BifurkIcons.Unlock, contentDescription = null, tint = if (fixed) c.sapin else c.inkMuted) }
                }
            }
        }
    }
    if (!state.namesAllowed && state.unnamed.isNotEmpty()) {
        var asking by remember { mutableStateOf(false) }
        if (asking) StopNamesDialog(viewModel::allowNames) { asking = false }
        TextButton(onClick = { asking = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Nommer les arrêts d'après leur commune", style = BifurkType.label) }
    }
    Text("Glissez un arrêt, ou touchez-le pour choisir où dormir. Le cadenas le garde quand vous changez les kilomètres.", style = BifurkType.bodySm, color = c.inkMuted)
    Button(onClick = { viewModel.save(onSaved) }, enabled = state.canSave, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(if (state.journey == null) "Créer le voyage" else "Enregistrer le découpage", style = BifurkType.label)
    }
}

/** Numéro d'une étape, comme sur la carte, cerné de la couleur de son tracé. */
@Composable
internal fun StageNumber(number: Int, tint: Color) {
    val shape = RoundedCornerShape(7.dp)
    Box(Modifier.size(28.dp).border(3.dp, tint, shape), contentAlignment = Alignment.Center) {
        Text("$number", style = BifurkType.label, color = BifurkTheme.colors.ink)
    }
}
