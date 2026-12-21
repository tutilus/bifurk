package fr.bifurk.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import fr.bifurk.model.LatLon
import fr.bifurk.ui.theme.BifurkColors
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

enum class MarkerKind(val image: String) { START("marker-start"), END("marker-end") }

data class MapMarker(val position: LatLon, val kind: MarkerKind)

private const val SOURCE = "bifurk-waypoints"
private const val LAYER = "bifurk-waypoints"
private const val KIND = "kind"
private const val ROUTE_SOURCE = "bifurk-route"
private const val ROUTE_CASING = "bifurk-route-casing"
private const val ROUTE_LINE = "bifurk-route-line"

/**
 * Ajoute au style le tracé (liseré puis trait, couleurs de la charte) et les marqueurs au-dessus.
 * À refaire à chaque changement de style.
 */
internal fun Style.installOverlays(colors: BifurkColors) {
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
            // Couleur unique en attendant la coloration par aménagement (tâches 1.6 et 1.8).
            PropertyFactory.lineColor(colors.cyclingPiste.toArgb()),
            PropertyFactory.lineWidth(6f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ),
    )
}

internal fun Style.showRoute(route: List<LatLon>) {
    val source = getSourceAs<GeoJsonSource>(ROUTE_SOURCE) ?: return
    if (route.size < 2) {
        source.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
    } else {
        source.setGeoJson(LineString.fromLngLats(route.map { Point.fromLngLat(it.lon, it.lat) }))
    }
}

/** Ajoute au style les images, la source et la couche des marqueurs (à refaire à chaque style). */
internal fun Style.installMarkers(colors: BifurkColors, density: Float) {
    addImage(MarkerKind.START.image, markerBitmap(colors, density, round = true))
    addImage(MarkerKind.END.image, markerBitmap(colors, density, round = false))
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
            addStringProperty(KIND, m.kind.image)
        }
    }
    getSourceAs<GeoJsonSource>(SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(features))
}

/**
 * Marqueurs de la charte : disque `sapin` (départ) ou carré arrondi `brique` (arrivée),
 * entourés d'un liseré `route-casing` de 3 dp.
 */
private fun markerBitmap(colors: BifurkColors, density: Float, round: Boolean): Bitmap {
    val size = (26 * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val outer = RectF(0f, 0f, size.toFloat(), size.toFloat())
    val casing = 3 * density
    val inner = RectF(casing, casing, size - casing, size - casing)
    fun draw(rect: RectF, color: Int, radius: Float) {
        paint.color = color
        if (round) canvas.drawOval(rect, paint) else canvas.drawRoundRect(rect, radius, radius, paint)
    }
    draw(outer, colors.routeCasing.toArgb(), 8 * density)
    draw(inner, (if (round) colors.sapin else colors.brique).toArgb(), 6 * density)
    return bitmap
}
