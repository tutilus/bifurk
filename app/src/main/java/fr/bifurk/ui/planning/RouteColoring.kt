package fr.bifurk.ui.planning

import androidx.compose.ui.graphics.Color
import fr.bifurk.model.ClassifiedSpan
import fr.bifurk.model.CyclingClass
import fr.bifurk.model.LatLon
import fr.bifurk.model.RouteClassification
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.SurfaceClass
import fr.bifurk.ui.map.RouteLine
import fr.bifurk.ui.theme.BifurkColors

/** Ce que montrent les couleurs du tracé, des barres et de la légende. */
enum class RouteColoring(val label: String) {
    CYCLING("Aménagement"),
    SURFACE("Type de voie"),
}

/** Part d'une catégorie dans un itinéraire, de 0 à 1. */
data class CategoryShare(val label: String, val color: Color, val ratio: Double)

private fun BifurkColors.of(cycling: CyclingClass) = when (cycling) {
    CyclingClass.TRACK -> cyclingPiste
    CyclingClass.DEDICATED -> cyclingDediee
    CyclingClass.SHARED -> cyclingPartagee
    CyclingClass.OFF_ROAD -> cyclingHorsChaussee
    CyclingClass.SLOW -> cyclingLente
    CyclingClass.OTHER -> cyclingAutres
}

private fun BifurkColors.of(surface: SurfaceClass) = when (surface) {
    SurfaceClass.ROAD -> surfaceRoute
    SurfaceClass.PATH -> surfaceChemin
    SurfaceClass.ROUGH -> surfaceTerre
    SurfaceClass.OTHER -> surfaceAutres
}

private fun RouteColoring.colorOf(span: ClassifiedSpan, colors: BifurkColors) = when (this) {
    RouteColoring.CYCLING -> colors.of(span.cycling)
    RouteColoring.SURFACE -> colors.of(span.surface)
}

/** Catégories présentes dans l'itinéraire, dans l'ordre de la charte. */
internal fun RouteColoring.shares(classes: RouteClassification, colors: BifurkColors): List<CategoryShare> = when (this) {
    RouteColoring.CYCLING -> CyclingClass.entries.map { CategoryShare(it.label, colors.of(it), classes.share(it)) }
    RouteColoring.SURFACE -> SurfaceClass.entries.map { CategoryShare(it.label, colors.of(it), classes.share(it)) }
}.filter { it.ratio > 0 }

internal fun RoutedTrack.positions(): List<LatLon> = points.map { LatLon(it.lat, it.lon) }

/** Tracé découpé par couleur ; les portions voisines de même catégorie sont réunies. */
internal fun RouteColoring.lines(track: RoutedTrack, classes: RouteClassification, colors: BifurkColors): List<RouteLine> {
    val points = track.positions()
    if (classes.spans.isEmpty()) return listOf(RouteLine(points, colors.routeInactive))
    val runs = mutableListOf<Triple<Int, Int, Color>>()
    for (span in classes.spans) {
        val color = colorOf(span, colors)
        val last = runs.lastOrNull()
        if (last != null && last.third == color && last.second == span.start) {
            runs[runs.lastIndex] = last.copy(second = span.end)
        } else {
            runs += Triple(span.start, span.end, color)
        }
    }
    return runs.map { (start, end, color) -> RouteLine(points.subList(start, end + 1), color) }
}
