package fr.bifurk.ui.planning

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.bifurk.model.CyclingClass
import fr.bifurk.model.LatLon
import fr.bifurk.ui.map.BifurkMap
import fr.bifurk.ui.map.MapMarker
import fr.bifurk.ui.map.RouteLine
import fr.bifurk.ui.map.MarkerKind
import fr.bifurk.ui.theme.BifurkColors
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

    val route = remember(state.selectedRoute, colors) { state.selectedRoute?.lines(colors).orEmpty() }

    Box(modifier.fillMaxSize()) {
        BifurkMap(
            tilesAllowed = tilesAllowed,
            markers = markers,
            route = route,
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
                onEnableRouting = viewModel::enableRouting,
                onOpenSettings = onOpenSettings,
                onRetry = viewModel::retryRoute,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(start = 16.dp, end = 16.dp, bottom = 32.dp)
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

internal fun BifurkColors.of(cycling: CyclingClass) = when (cycling) {
    CyclingClass.TRACK -> cyclingPiste
    CyclingClass.DEDICATED -> cyclingDediee
    CyclingClass.SHARED -> cyclingPartagee
    CyclingClass.OFF_ROAD -> cyclingHorsChaussee
    CyclingClass.SLOW -> cyclingLente
    CyclingClass.OTHER -> cyclingAutres
}

/** Tracé découpé par aménagement ; les portions voisines de même catégorie sont réunies. */
private fun VariantState.Ready.lines(colors: BifurkColors): List<RouteLine> {
    val points = track.points.map { LatLon(it.lat, it.lon) }
    if (stats.classes.spans.isEmpty()) return listOf(RouteLine(points, colors.cyclingAutres))
    val runs = mutableListOf<Triple<Int, Int, CyclingClass>>()
    for (s in stats.classes.spans) {
        val last = runs.lastOrNull()
        if (last != null && last.third == s.cycling && last.second == s.start) {
            runs[runs.lastIndex] = last.copy(second = s.end)
        } else {
            runs += Triple(s.start, s.end, s.cycling)
        }
    }
    return runs.map { (start, end, cycling) -> RouteLine(points.subList(start, end + 1), colors.of(cycling)) }
}
