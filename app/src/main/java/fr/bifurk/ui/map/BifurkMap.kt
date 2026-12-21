package fr.bifurk.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import fr.bifurk.BuildConfig
import fr.bifurk.ui.theme.BifurkTheme
import fr.bifurk.ui.theme.BifurkType
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** Style vide utilisé quand l'utilisateur refuse le téléchargement des tuiles (fond `map-ground`). */
private fun blankStyle(ground: Color) = """
{"version":8,"sources":{},"layers":[
 {"id":"background","type":"background","paint":{"background-color":"${ground.toHex()}"}}]}
"""

private fun Color.toHex() = "#%06X".format(toArgb() and 0xFFFFFF)

/**
 * Carte MapLibre intégrée à Compose. Le cycle de vie de la MapView suit celui de l'écran.
 *
 * @param tilesAllowed si faux, aucune requête de tuiles n'est faite (fond uni).
 */
@Composable
fun BifurkMap(
    tilesAllowed: Boolean,
    modifier: Modifier = Modifier,
    initialCenter: LatLng = LatLng(48.8566, 2.3522),
    initialZoom: Double = 11.0,
) {
    val context = LocalContext.current
    val colors = BifurkTheme.colors
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
            getMapAsync { map ->
                map.cameraPosition = CameraPosition.Builder()
                    .target(initialCenter)
                    .zoom(initialZoom)
                    .build()
            }
        }
    }

    LaunchedEffect(tilesAllowed, colors) {
        mapView.getMapAsync { map ->
            val style = if (tilesAllowed) {
                Style.Builder().fromUri(BuildConfig.MAP_STYLE_URL)
            } else {
                Style.Builder().fromJson(blankStyle(colors.mapGround))
            }
            map.setStyle(style)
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
