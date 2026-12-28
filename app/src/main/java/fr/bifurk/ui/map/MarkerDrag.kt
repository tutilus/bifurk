package fr.bifurk.ui.map

import android.annotation.SuppressLint
import android.graphics.PointF
import android.view.MotionEvent
import android.view.View
import fr.bifurk.model.LatLon
import org.maplibre.android.maps.MapLibreMap
import kotlin.math.hypot

/**
 * Glisser-déposer des marqueurs, et d'un point tiré du tracé. Un geste qui commence sur un marqueur le
 * déplace ; un appui long sur le tracé en tire un point ([pull]) ; tous les autres restent à la carte.
 *
 * @param markerAfter marqueur qui suit un endroit du tracé ;
 * @param onPreview marqueurs à dessiner pendant le geste, et trait qui relie le point déplacé à ses voisins ;
 * @param onDrop marqueur déposé, seulement s'il a bougé de plus de [slop] pixels ;
 * @param onTap marqueur touché sans être déplacé ;
 * @param onPull point tiré du tracé, de l'endroit saisi à celui où il est déposé (le même s'il n'a pas bougé).
 */
internal class MarkerDrag(
    private val map: MapLibreMap,
    private val radius: Float,
    private val slop: Int,
    private val markers: () -> List<MapMarker>,
    private val markerAfter: (LatLon) -> Long?,
    private val onPreview: (List<MapMarker>, List<LatLon>) -> Unit,
    private val onDrop: (Long, LatLon) -> Unit,
    private val onTap: (Long) -> Unit,
    private val onPull: (LatLon, LatLon) -> Unit,
) : View.OnTouchListener {
    private class Grab(val marker: MapMarker, val downX: Float, val downY: Float, val dx: Float, val dy: Float) {
        var moved = false
    }

    /** Point tiré du tracé ; [downX] et [downY] : place du doigt quand il l'a saisi. */
    private class Pull(val from: LatLon, val before: Long?, val downX: Float, val downY: Float) {
        var moved = false
        var started = false
    }

    private var grab: Grab? = null
    private var pull: Pull? = null

    /** À appeler pendant l'appui long : la suite du geste déplace le point au lieu de la carte. */
    fun pull(from: LatLon) {
        val p = map.projection.toScreenLocation(from.toMapLibre())
        pull = Pull(from, markerAfter(from), p.x, p.y).also { preview(it, from) }
    }

    @SuppressLint("ClickableViewAccessibility") // le même changement se fait par la recherche
    override fun onTouch(view: View, event: MotionEvent): Boolean {
        pull?.let { return onPullTouch(it, view, event) }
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
                    val shown = markers().moved(g.marker.id, position)
                    onPreview(shown, linksOf(shown, g.marker.id))
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (g == null) return false
                grab = null
                if (g.moved) {
                    val position = g.positionAt(event)
                    onPreview(markers().moved(g.marker.id, position), emptyList())
                    onDrop(g.marker.id, position)
                } else {
                    onTap(g.marker.id)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (g == null) return false
                grab = null
                onPreview(markers(), emptyList())
                return true
            }
        }
        return g != null
    }

    private fun onPullTouch(p: Pull, view: View, event: MotionEvent): Boolean {
        if (!p.started) {
            p.started = true
            // La carte a reçu le début du geste : sans annulation, elle l'attendrait encore.
            MotionEvent.obtain(event).let {
                it.action = MotionEvent.ACTION_CANCEL
                view.onTouchEvent(it)
                it.recycle()
            }
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (hypot(event.x - p.downX, event.y - p.downY) > slop) p.moved = true
                if (p.moved) preview(p, positionOf(event))
            }
            MotionEvent.ACTION_UP -> {
                pull = null
                onPreview(markers(), emptyList())
                onPull(p.from, if (p.moved) positionOf(event) else p.from)
            }
            // Un nouvel appui veut dire que la fin du geste s'est perdue.
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_DOWN -> {
                pull = null
                onPreview(markers(), emptyList())
                return event.actionMasked == MotionEvent.ACTION_CANCEL
            }
        }
        return true
    }

    private fun preview(p: Pull, position: LatLon) {
        val shown = markers().toMutableList()
        val index = shown.indexOfFirst { it.id == p.before }.takeIf { it >= 0 } ?: shown.size
        shown.add(index, MapMarker(PULLED_ID, position, MarkerKind.STEP))
        onPreview(shown, linksOf(shown, PULLED_ID))
    }

    private fun List<MapMarker>.moved(id: Long, position: LatLon) = map { if (it.id == id) it.copy(position = position) else it }

    private fun positionOf(event: MotionEvent): LatLon =
        map.projection.fromScreenLocation(PointF(event.x, event.y)).let { LatLon(it.latitude, it.longitude) }

    private fun Grab.positionAt(event: MotionEvent): LatLon =
        map.projection.fromScreenLocation(PointF(event.x + dx, event.y + dy)).let { LatLon(it.latitude, it.longitude) }

    private fun LatLon.toMapLibre() = org.maplibre.android.geometry.LatLng(lat, lon)

    private companion object {
        const val PULLED_ID = -1L
    }
}
