package fr.bifurk.ui.map

import android.view.ViewConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import fr.bifurk.BuildConfig
import fr.bifurk.model.LatLon
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType
import kotlinx.coroutines.delay
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** Style vide utilisé quand l'utilisateur refuse le téléchargement des tuiles (fond `map-ground`). */
private fun blankStyle(ground: Color) = """
{"version":8,"sources":{},"layers":[
 {"id":"background","type":"background","paint":{"background-color":"${ground.toHex()}"}}]}
"""

private fun Color.toHex() = "#%06X".format(toArgb() and 0xFFFFFF)

/** Coins sud-ouest et nord-est (un seul point si tout est confondu, rien si la liste est vide). */
private fun corners(points: List<LatLon>): List<LatLon> = if (points.isEmpty()) {
    emptyList()
} else {
    listOf(
        LatLon(points.minOf { it.lat }, points.minOf { it.lon }),
        LatLon(points.maxOf { it.lat }, points.maxOf { it.lon }),
    ).distinct()
}

private fun LatLon.toLatLng() = LatLng(lat, lon)
private fun LatLng.toLatLon() = LatLon(latitude, longitude)

/**
 * Carte MapLibre intégrée à Compose. Le cycle de vie de la MapView suit celui de l'écran.
 *
 * @param tilesAllowed si faux, aucune requête de tuiles n'est faite (fond uni) ;
 * @param markers départ et arrivée ; la caméra se cadre dessus quand ils changent ;
 * @param route tracé calculé, par portions de couleur (vide s'il n'y en a pas) ; la caméra se cadre sur l'ensemble des tracés ;
 * @param otherRoutes variantes non sélectionnées, en gris ; [onRouteTap] reçoit l'identifiant de celle touchée ;
 * @param topInset,bottomInset hauteurs masquées par les panneaux depuis chaque bord, évitées lors du cadrage ;
 * @param onCenterChange centre de la carte à chaque déplacement (recherche d'adresse, choix d'un point) ;
 * @param onLongPress appui long sur la carte ;
 * @param onMarkerMoved marqueur déposé ailleurs, après un glisser-déposer.
 */
@Composable
fun BifurkMap(
    tilesAllowed: Boolean,
    modifier: Modifier = Modifier,
    markers: List<MapMarker> = emptyList(),
    route: List<RouteLine> = emptyList(),
    otherRoutes: List<OtherRoute> = emptyList(),
    onRouteTap: (String) -> Unit = {},
    topInset: Dp = 0.dp,
    bottomInset: Dp = 0.dp,
    onCenterChange: (LatLon) -> Unit = {},
    onLongPress: (LatLon) -> Unit = {},
    onMarkerMoved: (Long, LatLon) -> Unit = { _, _ -> },
    initialCenter: LatLng = LatLng(48.8566, 2.3522),
    initialZoom: Double = 11.0,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val colors = BifurkTheme.colors
    val currentOnCenterChange by rememberUpdatedState(onCenterChange)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnMarkerMoved by rememberUpdatedState(onMarkerMoved)
    val currentMarkers by rememberUpdatedState(markers)
    val currentOnRouteTap by rememberUpdatedState(onRouteTap)
    val currentTopInset by rememberUpdatedState(topInset)
    val currentBottomInset by rememberUpdatedState(bottomInset)
    var style by remember { mutableStateOf<Style?>(null) }

    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
            getMapAsync { map ->
                map.cameraPosition = CameraPosition.Builder()
                    .target(initialCenter)
                    .zoom(initialZoom)
                    .build()
                map.addOnMapClickListener { position ->
                    val id = map.otherRouteAt(position, radius = 16 * density.density)
                    id?.let(currentOnRouteTap)
                    id != null
                }
                map.addOnMapLongClickListener { position ->
                    currentOnLongPress(position.toLatLon())
                    true
                }
                map.addOnCameraMoveListener { map.cameraPosition.target?.let { currentOnCenterChange(it.toLatLon()) } }
                map.addOnCameraIdleListener { map.cameraPosition.target?.let { currentOnCenterChange(it.toLatLon()) } }
                setOnTouchListener(
                    MarkerDrag(
                        map = map,
                        radius = 24 * density.density,
                        slop = ViewConfiguration.get(context).scaledTouchSlop,
                        markers = { currentMarkers },
                        onPreview = { style?.showMarkers(it) },
                        onDrop = { id, position -> currentOnMarkerMoved(id, position) },
                    ),
                )
            }
        }
    }

    LaunchedEffect(tilesAllowed, colors) {
        mapView.getMapAsync { map ->
            val builder = if (tilesAllowed) {
                Style.Builder().fromUri(BuildConfig.MAP_STYLE_URL)
            } else {
                Style.Builder().fromJson(blankStyle(colors.mapGround))
            }
            style = null
            map.setStyle(builder) { loaded ->
                loaded.installOverlays(colors)
                loaded.installMarkers(colors, density.density)
                style = loaded
            }
        }
    }

    LaunchedEffect(style, markers) {
        style?.showMarkers(markers)
    }
    LaunchedEffect(style, otherRoutes) {
        style?.showOtherRoutes(otherRoutes)
    }
    LaunchedEffect(style, route) {
        style?.showRoute(route)
    }

    // Cadrage sur l'ensemble des tracés : il ne bouge pas quand on passe d'une variante à l'autre.
    val frame = remember(route, otherRoutes, markers) {
        corners(route.flatMap { it.points } + otherRoutes.flatMap { it.points } + markers.map { it.position })
    }
    // Refait aussi quand une variante de plus arrive : la fiche grandit, même si les tracés tiennent
    // dans le même cadre.
    LaunchedEffect(frame, otherRoutes.size) {
        if (frame.isEmpty()) return@LaunchedEffect
        // Laisse la fiche du bas prendre sa nouvelle hauteur, pour ne pas cadrer dessous.
        delay(150)
        val px = { v: Dp -> with(density) { v.roundToPx() } }
        mapView.getMapAsync { map ->
            val update = if (frame.size >= 2) {
                val bounds = LatLngBounds.Builder().apply { frame.forEach { include(it.toLatLng()) } }.build()
                CameraUpdateFactory.newLatLngBounds(bounds, px(40.dp), px(currentTopInset + 28.dp), px(40.dp), px(currentBottomInset + 28.dp))
            } else {
                CameraUpdateFactory.newLatLngZoom(frame.first().toLatLng(), 15.0)
            }
            map.animateCamera(update, 600)
        }
    }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onDestroy()
        }
    }

    Box(modifier) {
        AndroidView(factory = { mapView })
        // Attribution ODbL toujours visible, en plus du bouton (i) de MapLibre.
        Text(
            text = "© les contributeurs d'OpenStreetMap",
            style = BifurkType.caption,
            color = colors.inkMuted,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(8.dp)
                .background(colors.surfaceRaised, MaterialTheme.shapes.small)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
        if (!tilesAllowed) {
            Text(
                "Fond de carte désactivé (réglages)",
                style = BifurkType.bodySm,
                color = colors.inkMuted,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}
