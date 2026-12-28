package fr.bifurk.analysis

import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.StopKind
import fr.bifurk.model.TrackPoint
import fr.bifurk.model.Trip
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Point d'un voyage. @property night l'utilisateur veut s'y arrêter : une étape y finit toujours. */
data class JourneyPoint(val place: Place, val night: Boolean = false)

/**
 * Étape d'un voyage découpé.
 *
 * @property arrival nature de l'arrêt où elle finit ;
 * @property arrivalPoint rang de cet arrêt parmi les points du voyage, ou `null` s'il vient du découpage ;
 * @property fromM,toM distances depuis le départ du voyage.
 */
data class StagePlan(val places: List<Place>, val arrival: StopKind, val arrivalPoint: Int?, val fromM: Double, val toM: Double)

/** Découpe un voyage en étapes, et recolle des étapes en un voyage. */
object StagePlanner {
    /** Une étape dépasse de 25 % au plus la distance voulue, plutôt que d'en ajouter une très courte. */
    private const val TOLERANCE = 1.25

    /** Un lieu de passage à moins de 10 % de la distance voulue vaut mieux qu'un arrêt au milieu de nulle part. */
    private const val SNAP = 0.1

    /** En dessous, deux arrêts n'en font qu'un. */
    private const val MIN_STAGE_M = 500.0

    /** En dessous, c'est le même endroit : une adresse et le point de carte voisin, par exemple. */
    private const val SAME_PLACE_M = 200.0

    /**
     * @param points départ, passages et arrivée, dans l'ordre ;
     * @param path tracé qui passe par eux ;
     * @param targetM distance voulue par étape.
     */
    fun plan(points: List<JourneyPoint>, path: TrackPath, targetM: Double): List<StagePlan> {
        require(points.size >= 2 && targetM > 0)
        val at = path.distancesOf(points.map { it.place.position })
        val inner = 1 until points.lastIndex
        val nights = inner.filter { points[it].night }
        /** Distance de l'arrêt, et rang du point qui s'y trouve. */
        val cuts = nights.map { at[it] to (it as Int?) }.toMutableList()
        val bounds = listOf(0.0) + nights.map { at[it] } + path.lengthM
        bounds.zipWithNext().forEach { (from, to) ->
            val count = ceil((to - from) / (targetM * TOLERANCE)).toInt().coerceAtLeast(1)
            for (i in 1 until count) {
                val wanted = from + (to - from) * i / count
                val near = inner.filter { at[it] > from && at[it] < to && abs(at[it] - wanted) <= targetM * SNAP }.minByOrNull { abs(at[it] - wanted) }
                cuts += (near?.let { at[it] } ?: wanted) to near
            }
        }
        // Les arrêts voulus restent, sauf au même endroit qu'un autre ; ceux du découpage s'effacent devant eux.
        val kept = cuts.sortedBy { it.first }.fold(emptyList<Pair<Double, Int?>>()) { list, cut ->
            val wantedNight = cut.second?.let { points[it].night } == true
            val previous = list.lastOrNull()?.first ?: 0.0
            if (wantedNight && cut.first - previous >= SAME_PLACE_M && path.lengthM - cut.first >= SAME_PLACE_M || (cut.first - previous >= MIN_STAGE_M && path.lengthM - cut.first >= MIN_STAGE_M)) list + cut else list
        }
        val ends = kept + (path.lengthM to points.lastIndex)
        var start = points.first().place
        var from = 0.0
        var nextPoint = 1
        return ends.mapIndexed { i, (to, point) ->
            val last = i == ends.lastIndex
            val end = point?.let { points[it].place } ?: stopAt(path, to)
            val until = point ?: (nextPoint until points.lastIndex).firstOrNull { at[it] >= to } ?: points.lastIndex
            val passages = (nextPoint until until).map { points[it].place }
            val kind = when {
                point == null -> StopKind.AUTO
                !last && points[point].night -> StopKind.FIXED
                else -> StopKind.VIA
            }
            StagePlan(listOf(start) + passages + end, kind, point, from, to).also {
                start = end
                from = to
                nextPoint = if (point == null) until else point + 1
            }
        }
    }

    /** Arrêt sans nom, posé sur le tracé à [distanceM] du départ du voyage ; [offsetM] : début de [path] dans le voyage. */
    fun stopAt(path: TrackPath, distanceM: Double, offsetM: Double = 0.0): Place =
        Place("Arrêt au km ${((offsetM + distanceM) / 1000).roundToInt()}", "", checkNotNull(path.positionAt(distanceM)))

    /** Points du voyage formé par ces étapes ; les arrêts d'un ancien découpage disparaissent. */
    fun points(stages: List<Trip>): List<JourneyPoint> = buildList {
        stages.forEachIndexed { i, stage ->
            val previous = stages.getOrNull(i - 1)
            if (previous == null || !joined(previous, stage)) add(JourneyPoint(stage.places.first(), night = previous != null))
            stage.places.subList(1, stage.places.lastIndex).forEach { add(JourneyPoint(it)) }
            val last = i == stages.lastIndex
            if (last || stage.arrival != StopKind.AUTO) add(JourneyPoint(stage.places.last(), night = !last && stage.arrival == StopKind.FIXED))
        }
    }

    /** Les étapes se suivent : la seconde part d'où finit la première. */
    fun joined(a: Trip, b: Trip): Boolean = distance(a.places.last().position, b.places.first().position) <= SAME_PLACE_M

    /** Distance approchée, en mètres. */
    fun distance(a: LatLon, b: LatLon): Double = hypot(a.lat - b.lat, (a.lon - b.lon) * cos(Math.toRadians(a.lat))) * 111_195.0

    /**
     * Reporte les remarques des anciennes étapes sur les nouvelles : chacune va à l'étape où tombe le milieu de l'ancienne.
     */
    fun carryNotes(old: List<Trip>, new: List<Trip>): List<Trip> {
        fun middles(stages: List<Trip>): List<Pair<Double, Double>> {
            val lengths = stages.map { (it.summary?.distanceM ?: 1).toDouble().coerceAtLeast(1.0) }
            val total = lengths.sum()
            var sum = 0.0
            return lengths.map { l -> (sum / total to (sum + l) / total).also { sum += l } }
        }
        val ranges = middles(new)
        val notes = old.zip(middles(old)).filter { it.first.note.isNotEmpty() }.groupBy(
            { (_, r) -> ranges.indexOfFirst { (r.first + r.second) / 2 < it.second }.let { i -> if (i < 0) new.lastIndex else i } },
            { it.first.note },
        )
        return new.mapIndexed { i, stage -> stage.copy(note = notes[i].orEmpty().joinToString("\n")) }
    }
}

/** Portion du tracé entre deux distances, pour en calculer les chiffres ; sans le détail des voies. */
fun RoutedTrack.slice(path: TrackPath, fromM: Double, toM: Double): RoutedTrack {
    val inside = points.indices.filter { path.distanceAt(it) > fromM && path.distanceAt(it) < toM }
    fun end(distanceM: Double, near: Int?): TrackPoint? = path.positionAt(distanceM)?.let { TrackPoint(it.lat, it.lon, near?.let(points::get)?.ele) }
    val scale = if (path.lengthM > 0) lengthM / path.lengthM else 0.0
    return RoutedTrack(
        listOfNotNull(end(fromM, inside.firstOrNull())) + inside.map(points::get) + listOfNotNull(end(toM, inside.lastOrNull())),
        emptyList(),
        ((toM - fromM) * scale).roundToInt(),
        outdatedSince,
    )
}
