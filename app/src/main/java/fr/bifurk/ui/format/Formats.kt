package fr.bifurk.ui.format

import fr.bifurk.model.LatLon
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val NBSP = '\u00A0'
private val FR = Locale.FRANCE

/** « 850 m », « 1,7 km », « 14,3 km », « 128 km » : précision adaptée à la distance. */
fun formatDistance(meters: Int): String = when {
    meters < 1_000 -> "${(meters / 10.0).roundToInt() * 10}${NBSP}m"
    meters < 100_000 -> String.format(FR, "%.1f", meters / 1000.0) + "${NBSP}km"
    else -> "${(meters / 1000.0).roundToInt()}${NBSP}km"
}

/** « 4 min », « 52 min », « 1 h 05 ». */
fun formatDuration(seconds: Int): String {
    val minutes = ((seconds + 30) / 60).coerceAtLeast(1)
    return if (minutes < 60) "$minutes${NBSP}min" else "${minutes / 60}${NBSP}h${NBSP}%02d".format(FR, minutes % 60)
}

/** « 78 % », à partir d'une part de 0 à 1. */
fun formatPercent(ratio: Double): String = "${(ratio * 100).roundToInt()}${NBSP}%"

/** Part d'une répartition : « 12 % », ou « < 1 % » plutôt que « 0 % » pour une catégorie présente. */
fun formatShare(ratio: Double): String = if (ratio > 0 && ratio < 0.005) "<${NBSP}1${NBSP}%" else formatPercent(ratio)

/** « 48.8443, 2.3733 » (environ 10 m) : point décimal, car la virgule sépare les deux valeurs. */
fun formatPosition(p: LatLon): String = String.format(Locale.ROOT, "%.4f, %.4f", p.lat, p.lon)

/** Longueur ronde d'une barre d'échelle : « 500 m », « 2 km ». */
fun formatScale(meters: Int): String = if (meters < 1_000) "$meters${NBSP}m" else "${meters / 1_000}${NBSP}km"

/** « +4 % » en montée, « −2 % » en descente, « 0 % » sur le plat. */
fun formatGrade(grade: Double): String {
    val rounded = grade.roundToInt()
    val sign = if (rounded > 0) "+" else if (rounded < 0) "−" else ""
    return "$sign${abs(rounded)}${NBSP}%"
}

/** « 12 décembre », dans le fuseau du téléphone. */
fun formatDay(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    DateTimeFormatter.ofPattern("d MMMM", FR).format(Instant.ofEpochMilli(epochMs).atZone(zone))

/** « 84 m ». */
fun formatElevation(meters: Int): String = "$meters${NBSP}m"
