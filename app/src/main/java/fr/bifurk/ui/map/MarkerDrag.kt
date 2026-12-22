package fr.bifurk.ui.map

import android.annotation.SuppressLint
import android.graphics.PointF
import android.view.MotionEvent
import android.view.View
import fr.bifurk.model.LatLon
import org.maplibre.android.maps.MapLibreMap
import kotlin.math.hypot

/**
 * Glisser-déposer des marqueurs. Un geste qui commence sur un marqueur le déplace ; tous les autres
 * restent à la carte.
 *
 * @param onPreview marqueurs à dessiner pendant le geste ;
 * @param onDrop marqueur déposé, seulement s'il a bougé de plus de [slop] pixels.
 */
internal class MarkerDrag(
    private val map: MapLibreMap,
    private val radius: Float,
    private val slop: Int,
    private val markers: () -> List<MapMarker>,
    private val onPreview: (List<MapMarker>) -> Unit,
    private val onDrop: (Long, LatLon) -> Unit,
) : View.OnTouchListener {
    private class Grab(val marker: MapMarker, val downX: Float, val downY: Float, val dx: Float, val dy: Float) {
        var moved = false
    }

    private var grab: Grab? = null

    @SuppressLint("ClickableViewAccessibility") // le même changement se fait par la recherche
    override fun onTouch(view: View, event: MotionEvent): Boolean {
        val g = grab
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val marker = map.markerAt(markers(), event.x, event.y, radius) ?: return false
                val p = map.projection.toScreenLocation(marker.position.toMapLibre())
                // Garde l'écart entre le doigt et le marqueur, pour qu'il ne saute pas.
                grab = Grab(marker, event.x, event.y, p.x - event.x, p.y - event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (g == null) return false
                if (hypot(event.x - g.downX, event.y - g.downY) > slop) g.moved = true
                if (g.moved) {
                    val position = g.positionAt(event)
                    onPreview(markers().map { if (it.id == g.marker.id) it.copy(position = position) else it })
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (g == null) return false
                grab = null
                if (g.moved) onDrop(g.marker.id, g.positionAt(event))
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (g == null) return false
                grab = null
                onPreview(markers())
                return true
            }
        }
        return g != null
    }

    private fun Grab.positionAt(event: MotionEvent): LatLon =
        map.projection.fromScreenLocation(PointF(event.x + dx, event.y + dy)).let { LatLon(it.latitude, it.longitude) }

    private fun LatLon.toMapLibre() = org.maplibre.android.geometry.LatLng(lat, lon)
}
