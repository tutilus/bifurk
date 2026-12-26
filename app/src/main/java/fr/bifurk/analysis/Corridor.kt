package fr.bifurk.analysis

import fr.bifurk.model.LatLon
import fr.bifurk.model.TrackPoint
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Bande de [radiusM] mètres de part et d'autre d'un tracé. Les segments sont rangés dans une grille dont les
 * cases ont au moins cette largeur : chercher un point ne regarde que les neuf cases voisines, pas tout le tracé.
 */
class Corridor(private val points: List<TrackPoint>, private val radiusM: Double) {
    /** @property distanceM distance depuis le départ du point du tracé le plus proche ; [gapM] : écart avec lui. */
    data class Hit(val distanceM: Double, val gapM: Double)

    private val distances = ElevationAnalyzer.cumulativeDistances(points)
    private val latCell = radiusM / METERS_PER_DEGREE
    // Un degré de longitude est le plus court à la latitude la plus haute : la case y a la bonne largeur.
    private val lonCell = latCell / cos(Math.toRadians(points.maxOfOrNull { abs(it.lat) } ?: 0.0)).coerceAtLeast(0.01)
    private val cells = HashMap<Long, MutableList<Int>>()
    private val latRange = points.map { it.lat }.rangeWithin(latCell)
    private val lonRange = points.map { it.lon }.rangeWithin(lonCell)

    init {
        for (i in 1..points.lastIndex) {
            val a = points[i - 1]
            val b = points[i]
            for (row in row(minOf(a.lat, b.lat))..row(maxOf(a.lat, b.lat))) {
                for (column in column(minOf(a.lon, b.lon))..column(maxOf(a.lon, b.lon))) {
                    cells.getOrPut(key(row, column)) { mutableListOf() } += i
                }
            }
        }
    }

    /** Écarte sans calcul les positions hors du rectangle qui entoure la bande ; [locate] fait le vrai tri. */
    fun mayContain(lat: Double, lon: Double) = lat in latRange && lon in lonRange

    /** @return `null` si la position est hors de la bande. */
    fun locate(position: LatLon): Hit? {
        var best: Hit? = null
        forEachNear(position) { _, hit -> if (hit.gapM < (best?.gapM ?: Double.MAX_VALUE)) best = hit }
        return best
    }

    /**
     * Tous les passages du tracé près de la position, dans l'ordre du trajet : deux pour un aller-retour. Les segments
     * qui se suivent forment un seul passage, représenté par son point le plus proche.
     */
    fun passes(position: LatLon): List<Hit> {
        val near = sortedMapOf<Int, Hit>()
        forEachNear(position) { segment, hit -> near[segment] = hit }
        val passes = mutableListOf<Hit>()
        var previous = -1
        for ((segment, hit) in near) {
            if (passes.isEmpty() || segment != previous + 1) passes += hit
            else if (hit.gapM < passes.last().gapM) passes[passes.lastIndex] = hit
            previous = segment
        }
        return passes
    }

    /** Segments à moins de [radiusM] ; un segment à cheval sur plusieurs cases peut venir plusieurs fois. */
    private inline fun forEachNear(position: LatLon, action: (Int, Hit) -> Unit) {
        val lonScale = cos(Math.toRadians(position.lat)) * METERS_PER_DEGREE
        val row = row(position.lat)
        val column = column(position.lon)
        for (r in row - 1..row + 1) for (c in column - 1..column + 1) {
            for (i in cells[key(r, c)] ?: continue) {
                val ax = (points[i - 1].lon - position.lon) * lonScale
                val ay = (points[i - 1].lat - position.lat) * METERS_PER_DEGREE
                val dx = (points[i].lon - points[i - 1].lon) * lonScale
                val dy = (points[i].lat - points[i - 1].lat) * METERS_PER_DEGREE
                val square = dx * dx + dy * dy
                val t = if (square == 0.0) 0.0 else (-(ax * dx + ay * dy) / square).coerceIn(0.0, 1.0)
                val gap = hypot(ax + t * dx, ay + t * dy)
                if (gap <= radiusM) action(i, Hit(distances[i - 1] + (distances[i] - distances[i - 1]) * t, gap))
            }
        }
    }

    private fun row(lat: Double) = floor(lat / latCell).toInt()
    private fun column(lon: Double) = floor(lon / lonCell).toInt()
    private fun key(row: Int, column: Int) = (row.toLong() shl 32) or (column.toLong() and 0xFFFFFFFFL)

    /** Un tracé vide donne un intervalle vide. */
    private fun List<Double>.rangeWithin(margin: Double): ClosedFloatingPointRange<Double> =
        if (isEmpty()) 1.0..0.0 else (min() - margin)..(max() + margin)

    companion object {
        private const val METERS_PER_DEGREE = 111_195.0

        /** Disque autour d'une position : la bande d'un tracé réduit à un point. */
        fun around(center: LatLon, radiusM: Double): Corridor =
            TrackPoint(center.lat, center.lon, null).let { Corridor(listOf(it, it), radiusM) }
    }
}
