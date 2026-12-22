package fr.bifurk.ui.map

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

private fun LatLon.toLatLng() = LatLng(lat, lon)

/**
 * Carte MapLibre intégrée à Compose. Le cycle de vie de la MapView suit celui de l'écran.
 *
 * @param tilesAllowed si faux, aucune requête de tuiles n'est faite (fond uni) ;
 * @param markers départ et arrivée ; la caméra se cadre dessus quand ils changent ;
 * @param route tracé calculé, par portions de couleur (vide s'il n'y en a pas) ; la caméra se cadre dessus quand il arrive ;
 * @param topInset hauteur masquée par le panneau du haut, évitée lors du cadrage ;
 * @param onCameraIdle centre de la carte après chaque déplacement (oriente la recherche d'adresse).
 */
@Composable
fun BifurkMap(
    tilesAllowed: Boolean,
    modifier: Modifier = Modifier,
    markers: List<MapMarker> = emptyList(),
    route: List<RouteLine> = emptyList(),
    topInset: Dp = 0.dp,
    bottomInset: Dp = 0.dp,
    onCameraIdle: (LatLon) -> Unit = {},
    initialCenter: LatLng = LatLng(48.8566, 2.3522),
    initialZoom: Double = 11.0,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val colors = BifurkTheme.colors
    val currentOnCameraIdle by rememberUpdatedState(onCameraIdle)
    var style by remember { mutableStateOf<Style?>(null) }

    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
            getMapAsync { map ->
                map.cameraPosition = CameraPosition.Builder()
                    .target(initialCenter)
                    .zoom(initialZoom)
                    .build()
                map.addOnCameraIdleListener {
                    map.cameraPosition.target?.let { currentOnCameraIdle(LatLon(it.latitude, it.longitude)) }
                }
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
    LaunchedEffect(style, route) {
        style?.showRoute(route)
    }

    // Cadrage seulement quand les positions ou le tracé changent (pas au changement de style).
    val positions = remember(route, markers) { route.flatMap { it.points }.ifEmpty { markers.map { it.position } } }
    LaunchedEffect(positions) {
        if (positions.isEmpty()) return@LaunchedEffect
        val px = { v: Dp -> with(density) { v.roundToPx() } }
        mapView.getMapAsync { map ->
            val points = positions.distinct()
            val update = if (points.size >= 2) {
                val bounds = LatLngBounds.Builder().apply { points.forEach { include(it.toLatLng()) } }.build()
                CameraUpdateFactory.newLatLngBounds(bounds, px(48.dp), px(topInset + 48.dp), px(48.dp), px(bottomInset + 64.dp))
            } else {
                CameraUpdateFactory.newLatLngZoom(points.first().toLatLng(), 15.0)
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
