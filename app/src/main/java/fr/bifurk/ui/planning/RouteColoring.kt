package fr.bifurk.ui.planning

import androidx.compose.ui.graphics.Color
import fr.bifurk.model.ClassifiedSpan
import fr.bifurk.model.LatLon
import fr.bifurk.model.RouteClassification
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.SafetyClass
import fr.bifurk.model.WayType
import fr.bifurk.ui.map.RouteLine
import fr.bifurk.ui.theme.BifurkColors

/** Ce que montrent les couleurs du tracé, des barres et de la légende. */
enum class RouteColoring(val label: String) {
    SAFETY("Cyclabilité"),
    WAY_TYPE("Type de voie"),
}

/** Part d'une catégorie dans un itinéraire, de 0 à 1. */
data class CategoryShare(val label: String, val color: Color, val ratio: Double)

private fun BifurkColors.of(safety: SafetyClass) = when (safety) {
    SafetyClass.CYCLING -> safetyCyclable
    SafetyClass.OFF_ROAD -> safetyHorsChaussee
    SafetyClass.QUIET -> safetyCalme
    SafetyClass.OTHER -> safetyAutres
}

private fun BifurkColors.of(type: WayType) = when (type) {
    WayType.GREENWAY -> typeVoieVerte
    WayType.TRACK -> typePiste
    WayType.LANE -> typeBande
    WayType.SHARED -> typePartagee
    WayType.ROAD -> typeRoute
    WayType.PATH -> typeChemin
    WayType.PEDESTRIAN -> typePietonne
}

private fun RouteColoring.colorOf(span: ClassifiedSpan, colors: BifurkColors) = when (this) {
    RouteColoring.SAFETY -> colors.of(span.safety)
    RouteColoring.WAY_TYPE -> colors.of(span.type)
}

/** Catégories présentes dans l'itinéraire, dans l'ordre de la charte. */
internal fun RouteColoring.shares(classes: RouteClassification, colors: BifurkColors): List<CategoryShare> = when (this) {
    RouteColoring.SAFETY -> SafetyClass.entries.map { CategoryShare(it.label, colors.of(it), classes.share(it)) }
    RouteColoring.WAY_TYPE -> WayType.entries.map { CategoryShare(it.label, colors.of(it), classes.share(it)) }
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
