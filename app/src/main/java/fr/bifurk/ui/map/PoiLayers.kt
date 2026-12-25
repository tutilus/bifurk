package fr.bifurk.ui.map

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import fr.bifurk.model.LatLon
import fr.bifurk.ui.theme.BifurkColors
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.hypot

/** Point d'intérêt sur la carte ; [icon] est une clé des icônes données à la carte. */
data class MapPoi(val position: LatLon, val icon: String)

/** Ce que désigne un appui parmi les points d'intérêt. */
internal sealed interface PoiHit {
    data class Single(val index: Int) : PoiHit
    data class Cluster(val position: LatLng) : PoiHit
}

private const val SOURCE = "bifurk-pois"
private const val LAYER = "bifurk-pois"
private const val CLUSTERS = "bifurk-pois-clusters"
private const val CLUSTER_COUNTS = "bifurk-pois-counts"
private const val ICON = "icon"
private const val INDEX = "index"
private const val POINT_COUNT = "point_count"

/** Au-delà de ce zoom, les points sont affichés un par un. */
private const val CLUSTER_MAX_ZOOM = 13

/** Décalage (dp) vers le haut à droite : au centre d'une ville, la zone serait sous le marqueur du départ ou de l'arrivée. */
private val CLUSTER_SHIFT = arrayOf(20f, -20f)

/**
 * Points d'intérêt au-dessus du tracé et sous les marqueurs, regroupés en zones de loin. À refaire à chaque style.
 *
 * @param numbered nombre écrit dans les zones : il faut les polices du fond de carte.
 */
internal fun Style.installPois(colors: BifurkColors, density: Float, icons: Map<String, ImageVector>, numbered: Boolean) {
    icons.forEach { (key, icon) ->
        addImage(imageName(key, false), poiBitmap(colors, density, icon, selected = false))
        addImage(imageName(key, true), poiBitmap(colors, density, icon, selected = true))
    }
    addSource(
        GeoJsonSource(SOURCE, GeoJsonOptions().withCluster(true).withClusterMaxZoom(CLUSTER_MAX_ZOOM).withClusterRadius(50)),
    )
    val isCluster = Expression.has(POINT_COUNT)
    addLayerBelow(
        SymbolLayer(LAYER, SOURCE).withFilter(Expression.not(isCluster)).withProperties(
            PropertyFactory.iconImage(Expression.get(ICON)),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        ),
        ABOVE_POIS,
    )
    addLayerBelow(
        CircleLayer(CLUSTERS, SOURCE).withFilter(isCluster).withProperties(
            PropertyFactory.circleRadius(17f),
            PropertyFactory.circleTranslate(CLUSTER_SHIFT),
            PropertyFactory.circleColor(colors.surfaceRaised.toArgb()),
            PropertyFactory.circleStrokeWidth(2f),
            PropertyFactory.circleStrokeColor(colors.inkMuted.toArgb()),
        ),
        ABOVE_POIS,
    )
    if (numbered) {
        addLayerBelow(
            SymbolLayer(CLUSTER_COUNTS, SOURCE).withFilter(isCluster).withProperties(
                PropertyFactory.textField(Expression.toString(Expression.get(POINT_COUNT))),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(13f),
                PropertyFactory.textTranslate(CLUSTER_SHIFT),
                PropertyFactory.textColor(colors.ink.toArgb()),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true),
            ),
            ABOVE_POIS,
        )
    }
}

internal fun Style.showPois(pois: List<MapPoi>, selected: Int?) {
    val features = pois.mapIndexed { i, poi ->
        Feature.fromGeometry(Point.fromLngLat(poi.position.lon, poi.position.lat)).apply {
            addStringProperty(ICON, imageName(poi.icon, i == selected))
            addNumberProperty(INDEX, i)
        }
    }
    getSourceAs<GeoJsonSource>(SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(features))
}

/** Point ou zone le plus proche de l'endroit touché, à moins de [radius] pixels. */
internal fun MapLibreMap.poiAt(position: LatLng, radius: Float): PoiHit? {
    val p = projection.toScreenLocation(position)
    val box = RectF(p.x - radius, p.y - radius, p.x + radius, p.y + radius)
    return queryRenderedFeatures(box, LAYER, CLUSTERS)
        .mapNotNull { feature -> (feature.geometry() as? Point)?.let { feature to LatLng(it.latitude(), it.longitude()) } }
        .minByOrNull { (_, at) -> projection.toScreenLocation(at).let { hypot(it.x - p.x, it.y - p.y) } }
        ?.let { (feature, at) ->
            if (feature.hasProperty(POINT_COUNT)) PoiHit.Cluster(at) else PoiHit.Single(feature.getNumberProperty(INDEX).toInt())
        }
}

private fun imageName(icon: String, selected: Boolean) = if (selected) "poi-$icon-selected" else "poi-$icon"

/** Icône au trait dans un disque clair cerné de gris ; le point sélectionné a les couleurs inversées. */
private fun poiBitmap(colors: BifurkColors, density: Float, icon: ImageVector, selected: Boolean): Bitmap {
    val size = (28 * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val center = size / 2f
    paint.color = (if (selected) colors.ink else colors.inkMuted).toArgb()
    canvas.drawCircle(center, center, center, paint)
    paint.color = (if (selected) colors.ink else colors.surfaceRaised).toArgb()
    canvas.drawCircle(center, center, center - 1.5f * density, paint)
    paint.color = (if (selected) colors.surfaceRaised else colors.ink).toArgb()
    paint.style = Paint.Style.STROKE
    paint.strokeCap = Paint.Cap.ROUND
    paint.strokeJoin = Paint.Join.ROUND
    val scale = 17 * density / icon.viewportWidth
    paint.strokeWidth = 2 * scale
    val place = Matrix().apply {
        setScale(scale, scale)
        postTranslate(center - icon.viewportWidth * scale / 2, center - icon.viewportHeight * scale / 2)
    }
    icon.root.filterIsInstance<VectorPath>().forEach {
        canvas.drawPath(it.pathData.toPath().asAndroidPath().apply { transform(place) }, paint)
    }
    return bitmap
}
