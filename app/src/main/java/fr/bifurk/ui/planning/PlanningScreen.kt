package fr.bifurk.ui.planning

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.bifurk.analysis.TrackPath
import fr.bifurk.ui.map.BifurkMap
import fr.bifurk.ui.map.MapMarker
import fr.bifurk.ui.map.OtherRoute
import fr.bifurk.ui.map.MarkerKind
import fr.bifurk.ui.theme.BifurkTheme

/** Écran principal du jalon 1 : la carte, avec la saisie des points et la comparaison par-dessus. */
@Composable
fun PlanningScreen(
    tilesAllowed: Boolean,
    onOpenSettings: () -> Unit,
    onOpenTrips: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlanningViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val colors = BifurkTheme.colors
    // Mesurées depuis les bords de la carte, barres système et marges comprises.
    var topInset by remember { mutableStateOf(0.dp) }
    var bottomInset by remember { mutableStateOf(0.dp) }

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
    // La fiche laisse toujours une bonne partie de la carte visible ; au-delà, elle défile.
    val maxCardHeight = (LocalConfiguration.current.screenHeightDp * 0.5f).dp

    Box(modifier.fillMaxSize()) {
        BifurkMap(
            tilesAllowed = tilesAllowed,
            markers = markers,
            route = route,
            otherRoutes = others,
            onRouteTap = viewModel::selectVariant,
            cursor = cursor,
            onSelectedRouteTap = viewModel::setCursor,
            onEmptyTap = viewModel::clearCursor,
            topInset = topInset,
            // Sans fiche affichée, sa dernière hauteur ne compte plus.
            bottomInset = if (state.route == RouteState.Idle || state.editing != null || state.picking != null) 0.dp else bottomInset,
            onCenterChange = viewModel::onMapMoved,
            onLongPress = { if (state.picking == null) viewModel.addFromMap(it) },
            onMarkerMoved = viewModel::moveMarker,
            modifier = Modifier.fillMaxSize(),
        )
        val panelModifier = Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(16.dp)
        if (state.picking != null) Reticle(Modifier.align(Alignment.Center))
        if (state.editing == null && state.picking == null) {
            RouteCard(
                route = state.route,
                selected = state.selectedVariant,
                onSelect = viewModel::selectVariant,
                coloring = state.coloring,
                onColoring = viewModel::setColoring,
                sections = sections,
                cursorM = state.cursorM,
                onCursor = viewModel::setCursor,
                onEnableRouting = viewModel::enableRouting,
                onOpenSettings = onOpenSettings,
                onRetry = viewModel::retryRoute,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(start = 16.dp, end = 16.dp, bottom = 32.dp)
                    .heightIn(max = maxCardHeight)
                    .onGloballyPositioned { bottomInset = with(density) { (it.parentHeight() - it.boundsInParent().top).toDp() } },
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
            else -> WaypointPanel(
                stops = state.stops,
                bikes = state.bikes,
                bike = state.bike,
                onBike = viewModel::selectBike,
                onEdit = viewModel::edit,
                onAddStep = viewModel::addStep,
                onRemove = viewModel::removeStop,
                onMove = viewModel::moveStop,
                onReverse = viewModel::reverse,
                onOpenSettings = onOpenSettings,
                onOpenTrips = onOpenTrips,
                modifier = panelModifier.onGloballyPositioned { topInset = with(density) { it.boundsInParent().bottom.toDp() } },
            )
        }
    }
}

private fun LayoutCoordinates.parentHeight() = parentLayoutCoordinates?.size?.height ?: 0

private val StopRole.marker
    get() = when (this) {
        StopRole.START -> MarkerKind.START
        StopRole.STEP -> MarkerKind.STEP
        StopRole.END -> MarkerKind.END
    }
