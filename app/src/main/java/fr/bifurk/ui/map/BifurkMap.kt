package fr.bifurk.ui.map

import android.graphics.Point
import android.graphics.PointF
import android.graphics.RectF
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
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
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** Style vide utilisé quand l'utilisateur refuse le téléchargement des tuiles (fond `map-ground`). */
private fun blankStyle(ground: Color) = """
{"version":8,"sources":{},"layers":[
 {"id":"background","type":"background","paint":{"background-color":"${ground.toHex()}"}}]}
"""

private fun Color.toHex() = "#%06X".format(toArgb() and 0xFFFFFF)

/** Mesuré au centre de l'écran, sur 100 pixels. */
private fun MapLibreMap.metersPerPixel(width: Int, height: Int): Double {
    val a = projection.fromScreenLocation(PointF(width / 2f - 50, height / 2f))
    val b = projection.fromScreenLocation(PointF(width / 2f + 50, height / 2f))
    return a.distanceTo(b) / 100
}

/** Déplace la carte juste assez pour que [position] soit dans [visible] (pixels) ; rien si elle y est déjà. */
private fun MapLibreMap.keepVisible(position: LatLon, visible: RectF) {
    if (visible.isEmpty) return
    val p = projection.toScreenLocation(position.toLatLng())
    val dx = p.x - p.x.coerceIn(visible.left, visible.right)
    val dy = p.y - p.y.coerceIn(visible.top, visible.bottom)
    if (dx == 0f && dy == 0f) return
    val center = projection.toScreenLocation(cameraPosition.target ?: return)
    moveCamera(CameraUpdateFactory.newLatLng(projection.fromScreenLocation(PointF(center.x + dx, center.y + dy))))
}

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
 * @param links traits pointillés, entre deux trajets qui ne se suivent pas ;
 * @param cursor repère du profil altimétrique, ramené dans la partie visible s'il en sort ;
 * @param onSelectedRouteTap appui sur le tracé sélectionné ;
 * @param onEmptyTap appui ailleurs que sur un tracé ;
 * @param pois points d'intérêt, regroupés en zones de loin ; toucher une zone zoome dessus ;
 * @param poiIcons icônes des points d'intérêt, par clé ;
 * @param selectedPoi place du point sélectionné dans [pois], gardé dans la partie visible ; [onPoiTap] reçoit celle du point touché ;
 * @param poiToggle bouton des points d'intérêt, s'il y a un trajet ;
 * @param topInset,bottomInset hauteurs masquées en ce moment depuis chaque bord : place des commandes et du repère ;
 * @param framePadding marges du cadrage sur le trajet, indépendantes des panneaux ouverts ;
 * @param onCenterChange centre de la carte à chaque déplacement (recherche d'adresse, choix d'un point) ;
 * @param onLongPress appui long sur la carte ;
 * @param onRoutePull point tiré du tracé sélectionné par un appui long puis un glissement (endroit saisi, endroit
 *   déposé) ; si `null`, l'appui long sur le tracé est celui de la carte ;
 * @param markerAfter marqueur qui suit un endroit du tracé sélectionné, pour relier le point tiré à ses voisins ;
 * @param onMarkerMoved marqueur déposé ailleurs, après un glisser-déposer, si [markersMovable], avec l'écart (m) que
 *   représente à ce zoom l'imprécision d'un doigt ; [onMarkerTap] : marqueur déplaçable touché sans bouger ;
 * @param markersRevision à changer pour remettre un marqueur déposé à sa place dans [markers], restés les mêmes.
 */
@Composable
fun BifurkMap(
    tilesAllowed: Boolean,
    modifier: Modifier = Modifier,
    markers: List<MapMarker> = emptyList(),
    route: List<RouteLine> = emptyList(),
    otherRoutes: List<OtherRoute> = emptyList(),
    onRouteTap: (String) -> Unit = {},
    links: List<List<LatLon>> = emptyList(),
    cursor: LatLon? = null,
    onSelectedRouteTap: (LatLon) -> Unit = {},
    onEmptyTap: () -> Unit = {},
    pois: List<MapPoi> = emptyList(),
    poiIcons: Map<String, ImageVector> = emptyMap(),
    selectedPoi: Int? = null,
    onPoiTap: (Int) -> Unit = {},
    poiToggle: PoiToggle? = null,
    topInset: Dp = 0.dp,
    bottomInset: Dp = 0.dp,
    framePadding: PaddingValues = PaddingValues(40.dp),
    onCenterChange: (LatLon) -> Unit = {},
    onLongPress: (LatLon) -> Unit = {},
    onRoutePull: ((LatLon, LatLon) -> Unit)? = null,
    markerAfter: (LatLon) -> Long? = { null },
    onMarkerMoved: (Long, LatLon, Double) -> Unit = { _, _, _ -> },
    onMarkerTap: (Long) -> Unit = {},
    markersMovable: Boolean = true,
    markersRevision: Int = 0,
    initialCenter: LatLng = LatLng(48.8566, 2.3522),
    initialZoom: Double = 11.0,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val colors = BifurkTheme.colors
    val currentOnCenterChange by rememberUpdatedState(onCenterChange)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnRoutePull by rememberUpdatedState(onRoutePull)
    val currentMarkerAfter by rememberUpdatedState(markerAfter)
    val currentMarkersMovable by rememberUpdatedState(markersMovable)
    val currentOnMarkerMoved by rememberUpdatedState(onMarkerMoved)
    val currentOnMarkerTap by rememberUpdatedState(onMarkerTap)
    val currentLinks by rememberUpdatedState(links)
    val currentMarkers by rememberUpdatedState(markers)
    val currentOnRouteTap by rememberUpdatedState(onRouteTap)
    val currentOnSelectedRouteTap by rememberUpdatedState(onSelectedRouteTap)
    val currentOnEmptyTap by rememberUpdatedState(onEmptyTap)
    val currentOnPoiTap by rememberUpdatedState(onPoiTap)
    val currentTopInset by rememberUpdatedState(topInset)
    val currentBottomInset by rememberUpdatedState(bottomInset)
    val currentFramePadding by rememberUpdatedState(framePadding)
    var style by remember { mutableStateOf<Style?>(null) }
    var metersPerDp by remember { mutableDoubleStateOf(0.0) }
    var mapHeight by remember { mutableStateOf(0.dp) }

    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
            getMapAsync { map ->
                map.cameraPosition = CameraPosition.Builder()
                    .target(initialCenter)
                    .zoom(initialZoom)
                    .build()
                map.addOnMapClickListener { position ->
                    // Petits et posés sur le tracé : ils passent avant lui.
                    when (val hit = map.poiAt(position, radius = 16 * density.density)) {
                        is PoiHit.Single -> {
                            currentOnPoiTap(hit.index)
                            return@addOnMapClickListener true
                        }
                        is PoiHit.Cluster -> {
                            map.animateCamera(CameraUpdateFactory.newLatLngZoom(hit.position, map.cameraPosition.zoom + 2), 400)
                            return@addOnMapClickListener true
                        }
                        null -> Unit
                    }
                    // Le tracé sélectionné d'abord, mais de près : une variante voisine reste facile à choisir.
                    val onSelected = map.selectedRouteAt(position, radius = 6 * density.density)
                    val other = if (onSelected) null else map.otherRouteAt(position, radius = 16 * density.density)
                    when {
                        other != null -> currentOnRouteTap(other)
                        onSelected || map.selectedRouteAt(position, radius = 16 * density.density) ->
                            currentOnSelectedRouteTap(position.toLatLon())
                        else -> currentOnEmptyTap()
                    }
                    true
                }
                val drag = MarkerDrag(
                    map = map,
                    radius = 24 * density.density,
                    slop = ViewConfiguration.get(context).scaledTouchSlop,
                    markers = { if (currentMarkersMovable) currentMarkers else emptyList() },
                    markerAfter = { currentMarkerAfter(it) },
                    onPreview = { shown, links ->
                        style?.showMarkers(shown)
                        style?.showAllLinks(currentLinks + listOf(links))
                    },
                    onDrop = { id, position -> currentOnMarkerMoved(id, position, metersPerDp * 12) },
                    onTap = { currentOnMarkerTap(it) },
                    onPull = { from, to -> currentOnRoutePull?.invoke(from, to) },
                )
                setOnTouchListener(drag)
                map.addOnMapLongClickListener { position ->
                    if (currentOnRoutePull != null && map.selectedRouteAt(position, radius = 16 * density.density)) {
                        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        drag.pull(position.toLatLon())
                    } else {
                        currentOnLongPress(position.toLatLon())
                    }
                    true
                }
                // La boussole de MapLibre serait cachée sous le panneau ; la vue d'ensemble remet le nord en haut.
                map.uiSettings.isCompassEnabled = false
                map.uiSettings.isLogoEnabled = false
                map.uiSettings.attributionGravity = Gravity.BOTTOM or Gravity.END
                fun cameraChanged() {
                    map.cameraPosition.target?.let { currentOnCenterChange(it.toLatLon()) }
                    metersPerDp = map.metersPerPixel(width, height) * density.density
                }
                map.addOnCameraMoveListener { cameraChanged() }
                map.addOnCameraIdleListener { cameraChanged() }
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
                loaded.installPois(colors, density.density, poiIcons, numbered = tilesAllowed)
                loaded.installMarkers(colors, density.density)
                style = loaded
            }
        }
    }

    LaunchedEffect(style, markers, markersRevision) {
        style?.showMarkers(markers)
    }
    LaunchedEffect(style, otherRoutes) {
        style?.showOtherRoutes(otherRoutes)
    }
    LaunchedEffect(style, route) {
        style?.showRoute(route)
    }
    LaunchedEffect(style, links) {
        style?.showAllLinks(links)
    }

    fun reveal(position: LatLon) {
        fun px(v: Dp) = with(density) { v.toPx() }
        mapView.getMapAsync { map ->
            map.keepVisible(position, RectF(px(32.dp), px(currentTopInset + 32.dp), mapView.width - px(32.dp), mapView.height - px(currentBottomInset + 32.dp)))
        }
    }
    LaunchedEffect(style, cursor) {
        style?.showCursor(cursor)
        if (cursor != null) reveal(cursor)
    }
    LaunchedEffect(style, pois, selectedPoi) {
        style?.showPois(pois, selectedPoi)
    }
    // La fiche ouverte ne doit pas cacher son point.
    LaunchedEffect(pois, selectedPoi, bottomInset) {
        selectedPoi?.let(pois::getOrNull)?.let { reveal(it.position) }
    }

    // Cadrage sur l'ensemble des tracés : il ne bouge pas quand on passe d'une variante à l'autre.
    val frame = remember(route, otherRoutes, markers) {
        corners(route.flatMap { it.points } + otherRoutes.flatMap { it.points } + markers.map { it.position })
    }
    fun overview() {
        if (frame.isEmpty()) return
        fun px(v: Dp) = with(density) { v.roundToPx() }
        mapView.getMapAsync { map ->
            val camera = if (frame.size >= 2) {
                val bounds = LatLngBounds.Builder().apply { frame.forEach { include(it.toLatLng()) } }.build()
                val f = currentFramePadding
                val padding = intArrayOf(
                    px(f.calculateLeftPadding(LayoutDirection.Ltr)),
                    px(f.calculateTopPadding()),
                    px(f.calculateRightPadding(LayoutDirection.Ltr)),
                    px(f.calculateBottomPadding()),
                )
                // Remet aussi le nord en haut.
                map.getCameraForLatLngBounds(bounds, padding, 0.0, 0.0)
            } else {
                CameraPosition.Builder().target(frame.first().toLatLng()).zoom(15.0).bearing(0.0).tilt(0.0).build()
            }
            camera?.let { map.animateCamera(CameraUpdateFactory.newCameraPosition(it), 600) }
        }
    }
    /** Zoome autour du centre de la partie visible, pas de l'écran : la fiche en cache le bas. */
    fun zoom(amount: Double) {
        val visibleCenter = with(density) { ((currentTopInset + mapHeight - currentBottomInset) / 2).roundToPx() }
        mapView.getMapAsync { map ->
            map.animateCamera(CameraUpdateFactory.zoomBy(amount, Point(mapView.width / 2, visibleCenter)), 250)
        }
    }
    LaunchedEffect(frame) {
        if (frame.isEmpty()) return@LaunchedEffect
        // Laisse le résultat réduit prendre sa hauteur, pour ne pas cadrer dessous.
        delay(150)
        overview()
    }

    // Le bouton (i) de MapLibre, avec les mentions du fond de carte, reste au-dessus du résultat.
    LaunchedEffect(bottomInset) {
        val side = with(density) { 8.dp.roundToPx() }
        val bottom = with(density) { (bottomInset + 6.dp).roundToPx() }
        mapView.getMapAsync { it.uiSettings.setAttributionMargins(0, 0, side, bottom) }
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

    Box(modifier.onSizeChanged { mapHeight = with(density) { it.height.toDp() } }) {
        AndroidView(factory = { mapView })
        // Commandes dans la partie visible, entre les deux panneaux. S'il manque de la place, il reste la
        // vue d'ensemble : le zoom se fait aussi à deux doigts.
        MapControls(
            showZoom = mapHeight - topInset - bottomInset >= if (poiToggle == null) 176.dp else 224.dp,
            onZoomIn = { zoom(1.0) },
            onZoomOut = { zoom(-1.0) },
            onOverview = if (frame.isNotEmpty()) ::overview else null,
            poiToggle = poiToggle,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = topInset + 8.dp, end = 12.dp),
        )
        mapScale(metersPerDp, maxWidthDp = 80f)?.let {
            ScaleBar(it, Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = bottomInset + 8.dp))
        }
        // Attribution ODbL toujours visible, en plus du bouton (i) de MapLibre.
        Text(
            text = "© OpenStreetMap",
            style = BifurkType.caption,
            color = colors.inkMuted,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 40.dp, bottom = bottomInset + 8.dp)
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
