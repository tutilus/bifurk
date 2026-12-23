package fr.bifurk.ui.planning

import androidx.compose.ui.graphics.Color
import fr.bifurk.analysis.TrackPath
import fr.bifurk.model.LatLon
import fr.bifurk.model.RouteStats
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.SafetyClass
import fr.bifurk.model.SlopeClass
import fr.bifurk.model.WayType
import fr.bifurk.ui.map.RouteLine
import fr.bifurk.ui.theme.BifurkColors

/** Ce que montrent les couleurs du tracé, des barres et de la légende. */
enum class RouteColoring(val label: String) {
    SAFETY("Cyclabilité"),
    WAY_TYPE("Type de voie"),
    SLOPE("Pente"),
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

private fun BifurkColors.of(slope: SlopeClass) = this.slope[slope.ordinal]

/** Catégories présentes dans l'itinéraire, dans l'ordre de la charte. */
internal fun RouteColoring.shares(stats: RouteStats, colors: BifurkColors): List<CategoryShare> = when (this) {
    RouteColoring.SAFETY -> SafetyClass.entries.map { CategoryShare(it.label, colors.of(it), stats.classes.share(it)) }
    RouteColoring.WAY_TYPE -> WayType.entries.map { CategoryShare(it.label, colors.of(it), stats.classes.share(it)) }
    RouteColoring.SLOPE -> {
        val classes = stats.elevation?.grades.orEmpty().map(SlopeClass::of)
        SlopeClass.entries.map { c -> CategoryShare(c.label, colors.of(c), classes.count { it == c }.toDouble() / classes.size.coerceAtLeast(1)) }
    }
}.filter { it.ratio > 0 }

internal fun RoutedTrack.positions(): List<LatLon> = points.map { LatLon(it.lat, it.lon) }

/** Portion d'une seule couleur, entre deux distances depuis le départ (m). */
internal data class RouteSection(val fromM: Double, val toM: Double, val color: Color)

/** Découpage par couleur, commun à la carte et au profil ; les portions voisines de même couleur sont réunies. */
internal fun RouteColoring.sections(path: TrackPath, stats: RouteStats, colors: BifurkColors): List<RouteSection> {
    val spans = stats.classes.spans
    val raw = when (this) {
        RouteColoring.SAFETY -> spans.map { RouteSection(path.distanceAt(it.start), path.distanceAt(it.end), colors.of(it.safety)) }
        RouteColoring.WAY_TYPE -> spans.map { RouteSection(path.distanceAt(it.start), path.distanceAt(it.end), colors.of(it.type)) }
        RouteColoring.SLOPE -> stats.elevation?.let { profile ->
            profile.grades.mapIndexed { i, grade -> RouteSection(i * profile.stepM, (i + 1) * profile.stepM, colors.of(SlopeClass.of(grade))) }
        }.orEmpty()
    }
    if (raw.isEmpty()) return listOf(RouteSection(0.0, path.lengthM, colors.routeInactive))
    val merged = mutableListOf<RouteSection>()
    for (section in raw) {
        val last = merged.lastOrNull()
        if (last != null && last.color == section.color && last.toM == section.fromM) {
            merged[merged.lastIndex] = last.copy(toM = section.toM)
        } else {
            merged += section
        }
    }
    return merged
}

/** Tracé à dessiner sur la carte. */
internal fun List<RouteSection>.lines(path: TrackPath): List<RouteLine> = map { RouteLine(path.slice(it.fromM, it.toM), it.color) }
