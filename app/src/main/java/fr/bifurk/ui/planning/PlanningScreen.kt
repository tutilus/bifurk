package fr.bifurk.ui.planning

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.bifurk.analysis.TrackPath
import fr.bifurk.data.trips.withPlaces
import fr.bifurk.ui.map.BifurkMap
import fr.bifurk.ui.map.MapMarker
import fr.bifurk.ui.map.MapPoi
import fr.bifurk.ui.map.OtherRoute
import fr.bifurk.ui.map.PoiToggle
import fr.bifurk.ui.poi.PoiCard
import fr.bifurk.ui.poi.PoiConsentDialog
import fr.bifurk.ui.poi.PoiIcons
import fr.bifurk.ui.poi.PoiListDialog
import fr.bifurk.ui.poi.PoiNotice
import fr.bifurk.ui.poi.PoiViewModel
import fr.bifurk.model.Place
import fr.bifurk.ui.map.MarkerKind
import fr.bifurk.ui.theme.BifurkTheme

/**
 * Écran principal : la carte, avec la saisie des points et la comparaison par-dessus.
 *
 * @param onContinue le trajet affiché devient la première étape d'un nouveau voyage ;
 * @param bottomBar les onglets sont sous l'écran, au-dessus des barres du système ;
 * @param journeyId voyage dont le trajet affiché est une étape, enregistrée ou nouvelle ; `null` s'il est ouvert seul.
 */
@Composable
fun PlanningScreen(
    tilesAllowed: Boolean,
    onOpenSettings: () -> Unit,
    onContinue: (List<Place>) -> Unit,
    modifier: Modifier = Modifier,
    journeyId: Long? = null,
    bottomBar: Boolean = false,
    onBackToJourney: () -> Unit = {},
    viewModel: PlanningViewModel = hiltViewModel(),
    poiViewModel: PoiViewModel = hiltViewModel(),
    journeysViewModel: JourneysViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val poi by poiViewModel.state.collectAsStateWithLifecycle()
    val journeys by journeysViewModel.journeys.collectAsStateWithLifecycle()
    val journey = journeys.find { it.id == journeyId }
    // En premier : les panneaux et la recherche se referment avant de revenir au voyage.
    BackHandler(enabled = journeyId != null, onBack = onBackToJourney)
    val density = LocalDensity.current
    val colors = BifurkTheme.colors
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val safeBottom = if (bottomBar) 0.dp else safe.calculateBottomPadding()
    // Hauteurs mesurées depuis les bords de la carte, barres système et marges comprises.
    var panelBottom by remember { mutableStateOf(0.dp) }
    var bannerHeight by remember { mutableStateOf(0.dp) }
    var sheetHeight by remember { mutableStateOf(0.dp) }
    var foldedSheetHeight by remember { mutableStateOf(160.dp) }

    // Un seul panneau ouvert à la fois. La saisie s'ouvre tant que le trajet est incomplet et se réduit
    // quand il est prêt, pour laisser la place à la carte.
    var open by rememberSaveable { mutableStateOf(OpenPanel.STOPS) }
    val context = LocalContext.current
    val complete = state.stops.waypoints() != null
    var wasComplete by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(complete) {
        if (complete != wasComplete) open = if (complete) OpenPanel.NONE else OpenPanel.STOPS
        wasComplete = complete
    }
    // Conservé pendant que le sélecteur de fichiers d'Android est à l'écran.
    var exporting by rememberSaveable { mutableStateOf(false) }
    val idle = state.editing == null && state.picking == null
    val stageHeight = if (journey != null && idle) bannerHeight else 0.dp
    val sheetShown = idle && state.route != RouteState.Idle

    BackHandler(enabled = idle && complete && open != OpenPanel.NONE) { open = OpenPanel.NONE }

    val track = state.selectedRoute?.track
    LaunchedEffect(track) { poiViewModel.setTrack(track) }
    val pois = remember(poi.pois) { poi.pois.map { MapPoi(it.poi.position, PoiIcons.key(it.poi)) } }
    val selectedPoi = poi.selected.takeIf { idle }
    BackHandler(enabled = selectedPoi != null) { poiViewModel.closeCard() }
    var recalculating by rememberSaveable { mutableStateOf(false) }
    if (recalculating) RecalculateDialog(viewModel::recalculate) { recalculating = false }
    // Un tracé importé ne se modifie qu'après un nouveau calcul.
    fun change(action: () -> Unit) = if (state.locked) recalculating = true else action()

    var listing by rememberSaveable { mutableStateOf(false) }
    if (listing && poi.pois.isNotEmpty()) {
        PoiListDialog(
            pois = poi.pois,
            onSelect = {
                listing = false
                poiViewModel.select(it)
            },
            onClose = { listing = false },
        )
    }
    if (poi.asking) PoiConsentDialog(onAccept = poiViewModel::acceptDownload, onRefuse = poiViewModel::refuseDownload)

    BackHandler(enabled = state.editing != null) { viewModel.cancelEdit() }
    BackHandler(enabled = state.picking != null) { viewModel.cancelPicking() }

    // Refusée ou acceptée, on continue : la source de position explique un refus.
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.useMyLocation()
    }

    val markers = remember(state.stops) {
        state.stops.items.mapNotNull { stop ->
            stop.place?.let { MapMarker(stop.id, it.position, state.stops.role(stop.id).marker, state.stops.number(stop.id)) }
        }
    }

    val path = remember(state.selectedRoute) { state.selectedRoute?.let { TrackPath(it.track.points) } }
    val sections = remember(path, state.coloring, colors) {
        val stats = state.selectedRoute?.stats
        if (path == null || stats == null) emptyList() else state.coloring.sections(path, stats, colors)
    }
    val route = remember(path, sections) { path?.let { sections.lines(it) }.orEmpty() }
    val cursor = remember(path, state.cursorM) { state.cursorM?.let { path?.positionAt(it) } }
    val others = remember(state.route, state.selectedVariant) {
        state.readyRoutes.filter { it.first != state.selectedVariant }.map { (variant, r) -> OtherRoute(variant.id, r.track.positions()) }
    }
    // Le détail laisse toujours une bonne partie de la carte visible ; au-delà, il défile.
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * if (bottomBar) 0.5f else 0.6f).dp

    val exported = state.selectedRoute
    val exportName = state.exportName
    if (exporting && exported != null && exportName != null) {
        ExportDialog(
            name = exportName,
            pointCount = exported.track.points.size,
            pois = poi.pois.map { it.poi },
            hasStays = state.stops.items.any { it.place?.stay?.private == true },
            export = state.export,
            onSave = viewModel::saveGpx,
            onShare = viewModel::shareGpx,
            onShareFailed = viewModel::shareFailed,
            onClose = {
                exporting = false
                viewModel.closeExport()
            },
        )
    }

    Box(modifier.fillMaxSize()) {
        BifurkMap(
            tilesAllowed = tilesAllowed,
            markers = markers,
            route = route,
            otherRoutes = others,
            onRouteTap = viewModel::selectVariant,
            cursor = cursor,
            onSelectedRouteTap = viewModel::setCursor,
            onEmptyTap = {
                viewModel.clearCursor()
                poiViewModel.closeCard()
            },
            pois = pois,
            poiIcons = PoiIcons.all,
            selectedPoi = selectedPoi?.let(poi.pois::indexOf),
            onPoiTap = { if (idle) poiViewModel.select(it) },
            poiToggle = if (idle && track != null) PoiToggle(poi.shown, poiViewModel::toggle) else null,
            topInset = if (idle && open == OpenPanel.STOPS) panelBottom else safe.calculateTopPadding() + stageHeight,
            bottomInset = if (sheetShown) sheetHeight else safeBottom,
            // Cadrage sur l'écran, panneaux réduits : ouvrir un panneau ne rétrécit pas le trajet.
            framePadding = PaddingValues(
                // La colonne d'icônes ne cache pas le départ.
                start = 84.dp,
                end = 40.dp,
                top = safe.calculateTopPadding() + stageHeight + 32.dp,
                bottom = foldedSheetHeight + 32.dp,
            ),
            onCenterChange = viewModel::onMapMoved,
            onLongPress = {
                when {
                    state.picking != null -> Unit
                    complete && !state.stops.canAdd ->
                        Toast.makeText(context, "${Stops.MAX} points au plus : retirez une étape pour en ajouter une.", Toast.LENGTH_LONG).show()
                    else -> change { viewModel.addFromMap(it) }
                }
            },
            onRoutePull = if (state.picking == null && state.stops.canAdd && !state.locked) viewModel::pullRoute else null,
            markerAfter = viewModel::stopAfter,
            onMarkerMoved = { id, position, _ -> viewModel.moveMarker(id, position) },
            markersMovable = !state.locked,
            modifier = Modifier.fillMaxSize(),
        )
        val panelModifier = Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .padding(top = stageHeight)
        if (journey != null && idle) {
            StageBanner(
                journey = journey,
                trip = state.openedTrip,
                canSave = state.stops.waypoints() != null && state.changed && !state.computing,
                onSave = {
                    if (state.openedTrip != null) {
                        val before = state.openedTrip
                        viewModel.updateTrip()
                        if (before != null) {
                            // Un nom proposé par Bifurk suit les nouveaux points, un nom choisi reste.
                            before.withPlaces(state.savedPlaces).name.takeIf { it != before.name }?.let { viewModel.renameTrip(before.id, it) }
                            journeysViewModel.joinNeighbours(journey, before, state.savedPlaces)
                        }
                    } else {
                        viewModel.saveTrip(state.suggestedName) { journeysViewModel.assign(it, journey.id) }
                    }
                    onBackToJourney()
                },
                onBack = onBackToJourney,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .onSizeChanged { bannerHeight = with(density) { it.height.toDp() } }
                    .padding(start = 12.dp, top = 8.dp, end = 12.dp),
            )
        }
        if (state.picking != null) Reticle(Modifier.align(Alignment.Center))
        if (idle) {
            PoiNotice(
                state = poi,
                onRetry = poiViewModel::retry,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 12.dp, end = 12.dp, bottom = (if (sheetShown) sheetHeight else safeBottom) + 44.dp),
            )
        }
        if (selectedPoi != null) {
            PoiCard(
                item = selectedPoi,
                canAdd = state.stops.canAdd,
                onAdd = {
                    change {
                        viewModel.addNearRoute(Place(selectedPoi.poi.title, "", selectedPoi.poi.position))
                        poiViewModel.closeCard()
                    }
                },
                onClose = poiViewModel::closeCard,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .heightIn(max = maxSheetHeight)
                    .onSizeChanged { sheetHeight = with(density) { it.height.toDp() } },
            )
        } else if (idle) {
            ResultSheet(
                route = state.route,
                places = state.stops.items.mapNotNull { it.place?.title },
                expanded = open == OpenPanel.RESULT,
                onExpanded = { open = if (it) OpenPanel.RESULT else OpenPanel.NONE },
                selected = state.selectedVariant,
                onSelect = viewModel::selectVariant,
                coloring = state.coloring,
                onColoring = viewModel::setColoring,
                sections = sections,
                water = poi.water,
                noCampsiteKm = poi.noCampsiteKm,
                pois = poi.pois,
                onListPois = { listing = true },
                cursorM = state.cursorM,
                onCursor = viewModel::setCursor,
                onEnableRouting = viewModel::enableRouting,
                onOpenSettings = onOpenSettings,
                onRetry = viewModel::retryRoute,
                onExport = { exporting = true },
                actions = if (journey != null) null else ({
                    TripActions(state, viewModel::keepTrip, viewModel::updateTrip) { onContinue(state.savedPlaces) }
                }),
                onRecalculate = if (state.locked) ({ recalculating = true }) else null,
                onShowImported = if (state.imported != null && !state.locked) viewModel::showImported else null,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .heightIn(max = maxSheetHeight)
                    .onSizeChanged {
                        sheetHeight = with(density) { it.height.toDp() }
                        if (open != OpenPanel.RESULT) foldedSheetHeight = sheetHeight
                    },
            )
        }
        val editing = state.editing
        val picking = state.picking
        when {
            picking != null -> PickBanner(
                label = state.stops.label(picking),
                onConfirm = viewModel::confirmPicking,
                onCancel = viewModel::cancelPicking,
                modifier = panelModifier,
            )
            editing != null -> SearchPanel(
                label = state.stops.label(editing),
                role = state.stops.role(editing),
                number = state.stops.number(editing),
                location = state.location,
                query = state.query,
                search = state.search,
                geocodingAllowed = state.geocodingAllowed,
                onQueryChange = viewModel::onQueryChange,
                onSearchNow = viewModel::searchNow,
                onSelect = viewModel::select,
                onBack = viewModel::cancelEdit,
                onEnableGeocoding = viewModel::enableGeocoding,
                onMyLocation = {
                    askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                },
                onPickOnMap = viewModel::startPicking,
                modifier = panelModifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
            )
            open != OpenPanel.STOPS -> WaypointRail(
                stops = state.stops,
                bikes = state.bikes,
                bike = state.bike,
                onBike = viewModel::selectBike,
                onOpenSettings = onOpenSettings,
                onNew = { viewModel.newTrip() },
                onExpand = { open = OpenPanel.STOPS },
                modifier = panelModifier,
            )
            else -> WaypointPanel(
                stops = state.stops,
                bikes = state.bikes,
                bike = state.bike,
                onBike = viewModel::selectBike,
                onEdit = { change { viewModel.edit(it) } },
                onAddStep = { change(viewModel::addStep) },
                onRemove = { change { viewModel.removeStop(it) } },
                onMove = { from, to -> change { viewModel.moveStop(from, to) } },
                onReverse = { change(viewModel::reverse) },
                onOpenSettings = onOpenSettings,
                onNew = { viewModel.newTrip() },
                onCollapse = { open = OpenPanel.NONE },
                modifier = panelModifier.onGloballyPositioned { panelBottom = with(density) { it.boundsInParent().bottom.toDp() } },
            )
        }
    }
}

private enum class OpenPanel { NONE, STOPS, RESULT }

private val StopRole.marker
    get() = when (this) {
        StopRole.START -> MarkerKind.START
        StopRole.STEP -> MarkerKind.STEP
        StopRole.END -> MarkerKind.END
    }
