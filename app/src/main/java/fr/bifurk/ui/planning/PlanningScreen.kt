package fr.bifurk.ui.planning

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.bifurk.ui.map.BifurkMap
import fr.bifurk.ui.map.MapMarker
import fr.bifurk.ui.map.OtherRoute
import fr.bifurk.ui.map.MarkerKind
import fr.bifurk.ui.theme.BifurkTheme

/** Écran principal du jalon 1 : la carte, avec la saisie du départ et de l'arrivée par-dessus. */
@Composable
fun PlanningScreen(
    tilesAllowed: Boolean,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlanningViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val colors = BifurkTheme.colors
    var panelHeight by remember { mutableStateOf(0.dp) }
    var cardHeight by remember { mutableStateOf(0.dp) }

    BackHandler(enabled = state.editing != null) { viewModel.cancelEdit() }

    val markers = listOfNotNull(
        state.start?.let { MapMarker(it.position, MarkerKind.START) },
        state.end?.let { MapMarker(it.position, MarkerKind.END) },
    )

    val route = remember(state.selectedRoute, state.coloring, colors) {
        state.selectedRoute?.let { state.coloring.lines(it.track, it.stats.classes, colors) }.orEmpty()
    }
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
            topInset = panelHeight,
            bottomInset = cardHeight,
            onCameraIdle = viewModel::onMapMoved,
            modifier = Modifier.fillMaxSize(),
        )
        val panelModifier = Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(16.dp)
        if (state.editing == null) {
            RouteCard(
                route = state.route,
                selected = state.selectedVariant,
                onSelect = viewModel::selectVariant,
                coloring = state.coloring,
                onColoring = viewModel::setColoring,
                onEnableRouting = viewModel::enableRouting,
                onOpenSettings = onOpenSettings,
                onRetry = viewModel::retryRoute,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(start = 16.dp, end = 16.dp, bottom = 32.dp)
                    .heightIn(max = maxCardHeight)
                    .onSizeChanged { cardHeight = with(density) { it.height.toDp() } },
            )
        }
        when (val editing = state.editing) {
            null -> WaypointPanel(
                start = state.start,
                end = state.end,
                onEdit = viewModel::edit,
                onSwap = viewModel::swap,
                onOpenSettings = onOpenSettings,
                modifier = panelModifier.onSizeChanged { panelHeight = with(density) { it.height.toDp() } },
            )
            else -> SearchPanel(
                endpoint = editing,
                query = state.query,
                search = state.search,
                geocodingAllowed = state.geocodingAllowed,
                onQueryChange = viewModel::onQueryChange,
                onSearchNow = viewModel::searchNow,
                onSelect = viewModel::select,
                onBack = viewModel::cancelEdit,
                onEnableGeocoding = viewModel::enableGeocoding,
                modifier = panelModifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
            )
        }
    }
}
