package fr.bifurk.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import fr.bifurk.model.LatLon
import fr.bifurk.ui.theme.BifurkColors
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.math.hypot

enum class MarkerKind { START, STEP, END }

/** @property number numéro affiché sur une étape ([MarkerKind.STEP]), de 1 à [MAX_STEP_NUMBER] ; 0 : sans numéro. */
data class MapMarker(val id: Long, val position: LatLon, val kind: MarkerKind, val number: Int = 0) {
    internal val image get() = if (kind == MarkerKind.STEP) "marker-step-$number" else "marker-${kind.name.lowercase()}"
}

internal const val MAX_STEP_NUMBER = 8

/** Portion de tracé d'une seule couleur. */
data class RouteLine(val points: List<LatLon>, val color: Color)

/** Tracé d'une variante non sélectionnée, que l'on peut toucher pour la choisir. */
data class OtherRoute(val id: String, val points: List<LatLon>)

private const val SOURCE = "bifurk-waypoints"
private const val LAYER = "bifurk-waypoints"
private const val KIND = "kind"
private const val COLOR = "color"
private const val ID = "id"
private const val OTHERS_SOURCE = "bifurk-other-routes"
internal const val OTHERS_LINE = "bifurk-other-routes-line"
private const val ROUTE_SOURCE = "bifurk-route"
private const val ROUTE_CASING = "bifurk-route-casing"
private const val ROUTE_LINE = "bifurk-route-line"
private const val CURSOR = "bifurk-cursor"
private const val LINKS = "bifurk-links"

/** Première couche au-dessus des points d'intérêt. */
internal const val ABOVE_POIS = LINKS

/**
 * Ajoute au style les autres variantes (gris, plus fines), puis par-dessus le tracé sélectionné
 * (liseré puis trait, couleurs de la charte).
 * À refaire à chaque changement de style.
 */
internal fun Style.installOverlays(colors: BifurkColors) {
    addSource(GeoJsonSource(OTHERS_SOURCE))
    addLayer(
        LineLayer(OTHERS_LINE, OTHERS_SOURCE).withProperties(
            PropertyFactory.lineColor(colors.routeInactive.toArgb()),
            PropertyFactory.lineWidth(4f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    addSource(GeoJsonSource(ROUTE_SOURCE))
    addLayer(
        LineLayer(ROUTE_CASING, ROUTE_SOURCE).withProperties(
            PropertyFactory.lineColor(colors.routeCasing.toArgb()),
            PropertyFactory.lineWidth(6f + 2 * 2f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    addLayer(
        LineLayer(ROUTE_LINE, ROUTE_SOURCE).withProperties(
            PropertyFactory.lineColor(Expression.toColor(Expression.get(COLOR))),
            PropertyFactory.lineWidth(6f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    addSource(GeoJsonSource(LINKS))
    addLayer(
        LineLayer(LINKS, LINKS).withProperties(
            PropertyFactory.lineColor(colors.ink.toArgb()),
            PropertyFactory.lineWidth(3f),
            PropertyFactory.lineDasharray(arrayOf(2f, 1.5f)),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
    addSource(GeoJsonSource(CURSOR))
    addLayer(
        CircleLayer(CURSOR, CURSOR).withProperties(
            PropertyFactory.circleRadius(6f),
            PropertyFactory.circleColor(colors.routeCasing.toArgb()),
            PropertyFactory.circleStrokeWidth(4f),
            PropertyFactory.circleStrokeColor(colors.ink.toArgb()),
        ),
    )
}

/** Repère du profil altimétrique : anneau `ink` sur le tracé. */
internal fun Style.showCursor(position: LatLon?) {
    val features = listOfNotNull(position).map { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) }
    getSourceAs<GeoJsonSource>(CURSOR)?.setGeoJson(FeatureCollection.fromFeatures(features))
}

/** Trait pointillé entre le point déplacé et ses voisins ; liste vide pour l'effacer. */
internal fun Style.showLinks(points: List<LatLon>) {
    val features = if (points.size >= 2) listOf(Feature.fromGeometry(points.toLineString())) else emptyList()
    getSourceAs<GeoJsonSource>(LINKS)?.setGeoJson(FeatureCollection.fromFeatures(features))
}

internal fun Style.showRoute(route: List<RouteLine>) {
    val features = route.filter { it.points.size >= 2 }.map { line ->
        Feature.fromGeometry(line.points.toLineString()).apply {
            addStringProperty(COLOR, "#%06X".format(line.color.toArgb() and 0xFFFFFF))
        }
    }
    getSourceAs<GeoJsonSource>(ROUTE_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(features))
}

internal fun Style.showOtherRoutes(routes: List<OtherRoute>) {
    val features = routes.filter { it.points.size >= 2 }.map { route ->
        Feature.fromGeometry(route.points.toLineString()).apply { addStringProperty(ID, route.id) }
    }
    getSourceAs<GeoJsonSource>(OTHERS_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(features))
}

/** Variante non sélectionnée dessinée à moins de [radius] pixels du point touché, s'il y en a une. */
internal fun MapLibreMap.otherRouteAt(position: LatLng, radius: Float): String? =
    queryRenderedFeatures(boxAround(position, radius), OTHERS_LINE).firstOrNull()?.getStringProperty(ID)

/** Vrai si le tracé sélectionné passe à moins de [radius] pixels du point touché. */
internal fun MapLibreMap.selectedRouteAt(position: LatLng, radius: Float): Boolean =
    queryRenderedFeatures(boxAround(position, radius), ROUTE_LINE).isNotEmpty()

private fun MapLibreMap.boxAround(position: LatLng, radius: Float): RectF {
    val p = projection.toScreenLocation(position)
    return RectF(p.x - radius, p.y - radius, p.x + radius, p.y + radius)
}

private fun List<LatLon>.toLineString() = LineString.fromLngLats(map { Point.fromLngLat(it.lon, it.lat) })

/** Ajoute au style les images, la source et la couche des marqueurs (à refaire à chaque style). */
internal fun Style.installMarkers(colors: BifurkColors, density: Float) {
    val origin = LatLon(0.0, 0.0)
    val markers = listOf(MapMarker(0, origin, MarkerKind.START), MapMarker(0, origin, MarkerKind.END)) +
        (0..MAX_STEP_NUMBER).map { MapMarker(0, origin, MarkerKind.STEP, it) }
    markers.forEach { addImage(it.image, markerBitmap(colors, density, it)) }
    addSource(GeoJsonSource(SOURCE))
    addLayer(
        SymbolLayer(LAYER, SOURCE).withProperties(
            PropertyFactory.iconImage(Expression.get(KIND)),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        ),
    )
}

internal fun Style.showMarkers(markers: List<MapMarker>) {
    val features = markers.map { m ->
        Feature.fromGeometry(Point.fromLngLat(m.position.lon, m.position.lat)).apply {
            addStringProperty(KIND, m.image)
        }
    }
    getSourceAs<GeoJsonSource>(SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(features))
}

/** Le point précédent, celui déplacé ([id]) et le suivant ; les marqueurs sont dans l'ordre du trajet. */
internal fun linksOf(markers: List<MapMarker>, id: Long): List<LatLon> {
    val i = markers.indexOfFirst { it.id == id }
    if (i < 0) return emptyList()
    return markers.subList((i - 1).coerceAtLeast(0), (i + 2).coerceAtMost(markers.size)).map { it.position }
}

/** Marqueur dont le centre est à moins de [radius] pixels du point ([x], [y]) de l'écran. */
internal fun MapLibreMap.markerAt(markers: List<MapMarker>, x: Float, y: Float, radius: Float): MapMarker? = markers
    .map { it to projection.toScreenLocation(LatLng(it.position.lat, it.position.lon)) }
    .map { (m, p) -> m to hypot(p.x - x, p.y - y) }
    .filter { it.second <= radius }
    .minByOrNull { it.second }?.first

/**
 * Marqueurs de la charte, entourés d'un liseré `route-casing` de 3 dp : disque `sapin` (départ),
 * disque `ink` numéroté (étape), carré arrondi `brique` (arrivée).
 */
private fun markerBitmap(colors: BifurkColors, density: Float, marker: MapMarker): Bitmap {
    val size = (26 * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val casing = 3 * density
    fun draw(inset: Float, color: Int, radius: Float) {
        paint.color = color
        val rect = RectF(inset, inset, size - inset, size - inset)
        if (marker.kind == MarkerKind.END) canvas.drawRoundRect(rect, radius, radius, paint) else canvas.drawOval(rect, paint)
    }
    val fill = when (marker.kind) {
        MarkerKind.START -> colors.sapin
        MarkerKind.STEP -> colors.ink
        MarkerKind.END -> colors.brique
    }
    draw(0f, colors.routeCasing.toArgb(), 8 * density)
    draw(casing, fill.toArgb(), 6 * density)
    if (marker.kind == MarkerKind.STEP && marker.number > 0) {
        paint.color = colors.surfaceRaised.toArgb()
        paint.textSize = 13 * density
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("${marker.number}", size / 2f, size / 2f - (paint.ascent() + paint.descent()) / 2, paint)
    }
    return bitmap
}
