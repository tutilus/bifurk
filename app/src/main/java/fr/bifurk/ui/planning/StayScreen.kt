package fr.bifurk.ui.planning

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.bifurk.analysis.TrackPath
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.Stay
import fr.bifurk.ui.format.formatDistance
import fr.bifurk.ui.map.BifurkMap
import fr.bifurk.ui.map.MapMarker
import fr.bifurk.ui.map.MarkerKind
import fr.bifurk.ui.theme.BifurkIcons
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType
import kotlin.math.roundToInt

/** Icône du lieu où l'on dort. */
internal val Stay.icon: ImageVector
    get() = when (this) {
        Stay.CAMPSITE -> BifurkIcons.Tent
        Stay.LODGING -> BifurkIcons.Bed
        Stay.BIVOUAC -> BifurkIcons.Moon
    }

private sealed interface StayStep {
    data object Choices : StayStep
    data object Address : StayStep

    /** Choix sur la carte, pour un lieu réservé ou un bivouac. */
    data class OnMap(val stay: Stay) : StayStep
}

/**
 * Choix du lieu où finit une étape.
 *
 * @param stop arrêt actuel, d'où l'on cherche les campings ;
 * @param path tracé du voyage autour de lui ; [onChoose] reçoit le lieu, avec sa nature.
 */
@Composable
internal fun StayScreen(
    stop: Place,
    path: TrackPath?,
    tilesAllowed: Boolean,
    onChoose: (Place) -> Unit,
    onClose: () -> Unit,
    viewModel: StayViewModel = hiltViewModel(),
) {
    val c = BifurkTheme.colors
    var step by remember { mutableStateOf<StayStep>(StayStep.Choices) }
    LaunchedEffect(stop) { viewModel.open(stop.position, path) }
    BackHandler { if (step == StayStep.Choices) onClose() else step = StayStep.Choices }

    when (val s = step) {
        StayStep.Choices -> Column(Modifier.fillMaxSize().background(c.surface).windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) { Icon(BifurkIcons.Back, contentDescription = "Retour", tint = c.ink) }
                Column {
                    Text("Où dormir ?", style = BifurkType.titleLg, color = c.ink)
                    Text(stop.title, style = BifurkType.bodySm, color = c.inkMuted)
                }
            }
            val campsites by viewModel.campsites.collectAsStateWithLifecycle()
            LazyColumn(contentPadding = PaddingValues(16.dp)) {
                item { Choice(Stay.LODGING.icon, "Un lieu réservé", "Chercher son adresse", { step = StayStep.Address }) }
                item { Choice(Stay.BIVOUAC.icon, "Un bivouac", "Choisir l'endroit sur la carte", { step = StayStep.OnMap(Stay.BIVOUAC) }) }
                item {
                    Text("Campings les plus proches", style = BifurkType.title, color = c.ink, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
                }
                when (val state = campsites) {
                    is CampsitesState.Ready -> {
                        if (state.campsites.isEmpty()) item { Info("Aucun camping signalé à moins de 15\u00A0km de l'arrêt.") }
                        items(state.campsites) { camp ->
                            val gap = camp.fromRouteM?.let { " · à ${formatDistance(it.roundToInt())} du parcours" }.orEmpty()
                            Choice(Stay.CAMPSITE.icon, camp.place.title, "À ${formatDistance(camp.fromStopM.roundToInt())} de l'arrêt$gap", { onChoose(camp.place) })
                        }
                        item { Info("Distances à vol d'oiseau. Données OpenStreetMap : vérifiez l'ouverture avant de partir.") }
                    }
                    CampsitesState.Loading -> item { CircularProgressIndicator(Modifier.padding(8.dp).size(24.dp), color = c.sapin, strokeWidth = 2.dp) }
                    is CampsitesState.NeedsFile -> item {
                        Info(
                            if (state.failed) {
                                "Téléchargement impossible. Vérifiez la connexion, puis réessayez."
                            } else {
                                "La liste vient d'un fichier de toute la France (environ 2,6\u00A0Mo). Votre voyage n'est pas envoyé."
                            },
                        )
                        Button(onClick = viewModel::download, modifier = Modifier.heightIn(min = 48.dp)) { Text("Télécharger les points d'intérêt", style = BifurkType.label) }
                    }
                    CampsitesState.Outdated -> item {
                        Info("Le fichier des points d'intérêt ne contient pas encore les campings.")
                        Button(onClick = viewModel::download, modifier = Modifier.heightIn(min = 48.dp)) { Text("Le mettre à jour", style = BifurkType.label) }
                    }
                }
            }
        }
        StayStep.Address -> {
            val search by viewModel.search.state.collectAsStateWithLifecycle()
            fun lodge(place: Place) = onChoose(place.copy(stay = Stay.LODGING))
            val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { viewModel.search.locate(::lodge) }
            Column(Modifier.fillMaxSize().background(c.surface).windowInsetsPadding(WindowInsets.safeDrawing)) {
                SearchPanel(
                    label = "Lieu réservé",
                    role = StopRole.END,
                    number = 0,
                    location = search.location,
                    query = search.query,
                    search = search.search,
                    geocodingAllowed = search.allowed,
                    onQueryChange = viewModel.search::onQueryChange,
                    onSearchNow = viewModel.search::searchNow,
                    onSelect = ::lodge,
                    onBack = { step = StayStep.Choices },
                    onEnableGeocoding = viewModel.search::enable,
                    onMyLocation = { askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
                    onPickOnMap = { step = StayStep.OnMap(Stay.LODGING) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        is StayStep.OnMap -> {
            var center by remember { mutableStateOf<LatLon?>(null) }
            val safe = WindowInsets.safeDrawing.asPaddingValues()
            // Seul l'arrêt sert au cadrage : il s'affiche sous le repère, et valider aussitôt ne le déplace pas.
            val markers = remember(stop) { listOf(MapMarker(0, stop.position, MarkerKind.STEP, movable = false)) }
            val route = remember(path) { path?.near(stop.position)?.let { listOf(it) }.orEmpty() }
            Box(Modifier.fillMaxSize()) {
                BifurkMap(
                    tilesAllowed = tilesAllowed,
                    markers = markers,
                    markersMovable = false,
                    links = route,
                    onCenterChange = { center = it },
                    topInset = safe.calculateTopPadding() + 200.dp,
                    bottomInset = safe.calculateBottomPadding(),
                    modifier = Modifier.fillMaxSize(),
                )
                Reticle(Modifier.align(Alignment.Center))
                Column(Modifier.align(Alignment.TopCenter).padding(top = safe.calculateTopPadding() + 8.dp, start = 12.dp, end = 12.dp)) {
                    PickBanner(
                        label = if (s.stay == Stay.BIVOUAC) "Bivouac" else "Lieu réservé",
                        onConfirm = {
                            center?.let { at ->
                                val point = mapPlace(at)
                                onChoose(if (s.stay == Stay.BIVOUAC) Place("Bivouac", point.title, at, s.stay) else point.copy(stay = s.stay))
                            }
                        },
                        onCancel = { step = StayStep.Choices },
                        note = "Bifurk ne sait pas si le bivouac y est permis : vérifiez les règles du lieu.".takeIf { s.stay == Stay.BIVOUAC },
                    )
                }
            }
        }
    }
}

/** Portion du tracé à 5 km de part et d'autre de [position]. */
private fun TrackPath.near(position: LatLon): List<LatLon> = nearest(position)?.let { slice(it - 5_000, it + 5_000) }.orEmpty()

@Composable
private fun Info(text: String) = Text(text, style = BifurkType.bodySm, color = BifurkTheme.colors.inkMuted, modifier = Modifier.padding(vertical = 8.dp))

@Composable
private fun Choice(icon: ImageVector, title: String, text: String, onClick: () -> Unit) {
    val c = BifurkTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.sapin)
        Column(Modifier.weight(1f)) {
            Text(title, style = BifurkType.subtitle, color = c.ink)
            Text(text, style = BifurkType.bodySm, color = c.inkMuted)
        }
    }
    HorizontalDivider(color = c.line)
}
