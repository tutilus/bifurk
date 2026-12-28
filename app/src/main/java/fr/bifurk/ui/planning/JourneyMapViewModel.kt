package fr.bifurk.ui.planning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.bifurk.analysis.StagePlanner
import fr.bifurk.analysis.TrackPath
import fr.bifurk.analysis.slice
import fr.bifurk.data.trips.JourneyStore
import fr.bifurk.data.trips.TripRouteException
import fr.bifurk.data.trips.StopNamer
import fr.bifurk.data.trips.TripRouter
import fr.bifurk.data.trips.isUnnamed
import fr.bifurk.data.trips.stageName
import fr.bifurk.data.trips.withPlaces
import fr.bifurk.model.Journey
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.StopKind
import fr.bifurk.model.Trip
import fr.bifurk.ui.map.MapMarker
import fr.bifurk.ui.map.MarkerKind
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Voyage entier sur la carte. Une étape du voyage est un trajet enregistré ; un arrêt sépare deux étapes.
 *
 * @property paths tracés déjà obtenus, par identifiant de trajet ;
 * @property errors raisons des tracés manquants, par identifiant de trajet ;
 * @property selected trajet mis en avant ;
 * @property moving arrêt déplacé, dont les étapes sont en cours de calcul : son marqueur et sa nouvelle place ;
 * @property busy les étapes changent, avec ou sans arrêt déplacé ;
 * @property undo étapes telles qu'elles étaient avant le dernier changement, et [done] ce qu'il a fait ;
 * @property message échec du dernier changement ;
 * @property revision change à la fin de chaque changement, réussi ou non.
 */
data class JourneyMapState(
    val journey: Journey? = null,
    val paths: Map<Long, TrackPath> = emptyMap(),
    val errors: Map<Long, String> = emptyMap(),
    val loading: Boolean = false,
    val selected: Long? = null,
    val moving: Pair<Long, LatLon>? = null,
    val busy: Boolean = false,
    val undo: List<Trip> = emptyList(),
    val done: String = "",
    val message: String? = null,
    val revision: Int = 0,
) {
    val trips: List<Trip> get() = journey?.trips.orEmpty()

    /** Numéro de chaque étape au milieu de son tracé, puis départ, arrêts et arrivée. L'arrêt d'identifiant n suit la n-ième étape. */
    val markers: List<MapMarker>
        get() {
            if (trips.isEmpty()) return emptyList()
            fun stop(id: Long, position: LatLon, kind: MarkerKind) =
                MapMarker(id, moving?.takeIf { it.first == id }?.second ?: position, kind, movable = movedStop(id, trips.first().places.first()).none { it.imported })
            val numbers = trips.mapIndexedNotNull { i, trip ->
                paths[trip.id]?.let { it.positionAt(it.lengthM / 2) }?.let { MapMarker(-100L - i, it, MarkerKind.STAGE, i + 1) }
            }
            return numbers + stop(0, trips.first().places.first().position, MarkerKind.START) + trips.mapIndexed { i, trip ->
                stop(i + 1L, trip.places.last().position, if (i == trips.lastIndex) MarkerKind.END else MarkerKind.STEP)
            }.let { if (journey?.loop == true) it.dropLast(1) else it }
        }

    /** Entre deux étapes qui ne se suivent pas : fin de la première et début de la seconde. */
    val gaps: List<List<LatLon>>
        get() = trips.zipWithNext().filterNot { (a, b) -> StagePlanner.joined(a, b) }.map { (a, b) -> listOf(a.places.last().position, b.places.first().position) }

    /** Trajet dont le tracé passe le plus près de [position]. */
    fun nearest(position: LatLon): Long? = paths.mapNotNull { (id, path) ->
        path.nearest(position)?.let(path::positionAt)?.let { id to StagePlanner.distance(it, position) }
    }.minByOrNull { it.second }?.first

    /** Étapes que sépare l'arrêt [marker] ; `null` pour le départ, l'arrivée ou deux étapes qui ne se suivent pas. */
    fun around(marker: Long): Pair<Trip, Trip>? {
        val before = trips.getOrNull(marker.toInt() - 1) ?: return null
        val after = trips.getOrNull(marker.toInt()) ?: return null
        return (before to after).takeIf { StagePlanner.joined(before, after) }
    }

    /** Étapes changées si l'arrêt [marker] passe à [place], sans changer leurs autres points. */
    fun movedStop(marker: Long, place: Place): List<Trip> {
        // Départ d'une balade : c'est aussi son arrivée, parfois dans la même étape.
        if (marker == 0L && journey?.loop == true) {
            val first = trips.first().let { it.withPlaces(listOf(place) + it.places.drop(1)) }
            val last = if (trips.size == 1) first else trips.last()
            val closed = last.withPlaces(last.places.dropLast(1) + place)
            return if (trips.size == 1) listOf(closed) else listOf(first, closed)
        }
        val before = trips.getOrNull(marker.toInt() - 1)
        val after = trips.getOrNull(marker.toInt())?.takeIf { before == null || StagePlanner.joined(before, it) }
        return listOfNotNull(
            before?.withPlaces(before.places.dropLast(1) + place),
            after?.withPlaces(listOf(place) + after.places.drop(1)),
        )
    }

    /** Distance entre le départ du voyage et celui de cette étape. */
    fun offsetM(tripId: Long): Double = trips.takeWhile { it.id != tripId }.sumOf { paths[it.id]?.lengthM ?: it.summary?.distanceM?.toDouble() ?: 0.0 }
}

/** Ce dont dépend le tracé d'un trajet : un changement oblige à le redemander. */
private data class PathKey(val positions: List<LatLon>, val bikeId: String, val variantId: String?, val imported: Boolean)

private val Trip.pathKey get() = PathKey(places.map { it.position }, bikeId, summary?.variantId, imported)

@HiltViewModel
class JourneyMapViewModel @Inject constructor(
    private val store: JourneyStore,
    private val router: TripRouter,
    private val namer: StopNamer,
) : ViewModel() {
    private val _state = MutableStateFlow(JourneyMapState())
    val state: StateFlow<JourneyMapState> = _state.asStateFlow()
    private var job: Job? = null
    private var moveJob: Job? = null
    private val tracks = mutableMapOf<Long, RoutedTrack>()

    /**
     * Suit le voyage et charge ses tracés l'un après l'autre ; un trajet impossible n'empêche pas de voir les autres.
     * Rappelé pour le même voyage, garde les tracés affichés en attendant et retente ceux qui manquent.
     */
    fun open(journeyId: Long) {
        job?.cancel()
        _state.update {
            if (it.journey?.id == journeyId) {
                it.copy(errors = emptyMap(), loading = true, undo = emptyList(), message = null)
            } else {
                JourneyMapState(loading = true)
            }
        }
        job = viewModelScope.launch {
            moveJob?.cancelAndJoin()
            _state.update { it.copy(moving = null, busy = false) }
            val journey = store.journeys.map { all -> all.find { it.id == journeyId } }.distinctUntilChanged()
            launch {
                journey.collect { j ->
                    val ids = j?.trips.orEmpty().map { it.id }.toSet()
                    _state.update {
                        it.copy(
                            journey = j,
                            paths = it.paths.filterKeys(ids::contains),
                            errors = it.errors.filterKeys(ids::contains),
                            selected = it.selected?.takeIf(ids::contains),
                        )
                    }
                }
            }
            val asked = mutableMapOf<Long, PathKey>()
            // Sans interrompre un calcul en cours : une remarque ou un nouvel ordre ne change aucun tracé.
            journey.conflate().collect { j ->
                j?.trips.orEmpty().filter { asked[it.id] != it.pathKey }.forEach { trip ->
                    _state.update { it.copy(loading = true) }
                    try {
                        val track = router.track(trip)
                        val path = TrackPath(track.points)
                        tracks[trip.id] = track
                        _state.update { it.copy(paths = it.paths + (trip.id to path), errors = it.errors - trip.id) }
                    } catch (e: TripRouteException) {
                        _state.update { it.copy(paths = it.paths - trip.id, errors = it.errors + (trip.id to e.message.orEmpty())) }
                    }
                    asked[trip.id] = trip.pathKey
                }
                _state.update { it.copy(loading = false) }
            }
        }
    }

    /**
     * Déplace un arrêt. Le long du tracé, à [toleranceM] près, il coupe ailleurs le même chemin ; à l'écart, il y fait passer
     * le parcours. L'arrêt devient fixe : un nouveau découpage le respecte.
     *
     * @param marker identifiant de l'arrêt dans [JourneyMapState.markers].
     */
    fun moveStop(marker: Long, position: LatLon, toleranceM: Double = 0.0) {
        val s = _state.value
        val moved = s.slidStop(marker, position, toleranceM) ?: s.movedStop(marker, mapPlace(position))
        if (moved.isEmpty() || moved.any { it.imported }) return
        val fixed = moved.mapIndexed { i, trip -> if (i == 0 && s.around(marker) != null) trip.copy(arrival = StopKind.FIXED) else trip }
        change("Arrêt déplacé.", marker to position) { trips ->
            val ready = fixed.map { router.recomputed(it) }
            trips.map { trip -> ready.find { it.id == trip.id } ?: trip }
        }
    }

    /** Lieu choisi pour la nuit : le parcours y passe, et un nouveau découpage le garde. */
    fun setStop(marker: Long, place: Place) {
        val moved = _state.value.movedStop(marker, place)
        if (moved.size != 2) return
        if (moved.any { it.imported }) return refuse("Une étape importée d'un fichier ne se modifie pas.")
        change("Lieu d'arrêt choisi.", marker to place.position) { trips ->
            val ready = listOf(router.recomputed(moved[0].copy(arrival = StopKind.FIXED)), router.recomputed(moved[1]))
            trips.map { trip -> ready.find { it.id == trip.id } ?: trip }
        }
    }

    fun renameStop(marker: Long, name: String) {
        val (a, _) = _state.value.around(marker) ?: return
        if (name.isBlank()) return
        val renamed = _state.value.movedStop(marker, a.places.last().copy(title = name.trim()))
        change("Arrêt renommé.") { trips -> trips.map { trip -> renamed.find { it.id == trip.id } ?: trip } }
    }

    /** Donne leur commune aux arrêts sans nom, une fois l'accord donné. */
    fun nameStops() {
        val unnamed = _state.value.trips.dropLast(1).count { it.places.last().isUnnamed }
        if (unnamed > 0) change("Arrêts nommés.") { trips -> trips }
    }

    /** Étapes voisines si l'arrêt glisse sur leur tracé ; les lieux de passage dépassés changent d'étape. */
    private fun JourneyMapState.slidStop(marker: Long, position: LatLon, toleranceM: Double): List<Trip>? {
        val (a, b) = around(marker) ?: return null
        val (trip, at) = listOf(a, b).mapNotNull { trip ->
            val path = paths[trip.id] ?: return@mapNotNull null
            path.nearest(position)?.let { Triple(trip, it, StagePlanner.distance(checkNotNull(path.positionAt(it)), position)) }
        }.minByOrNull { it.third }?.takeIf { it.third <= toleranceM } ?: return null
        val path = paths.getValue(trip.id)
        if (at < MIN_STAGE_M && trip == a || path.lengthM - at < MIN_STAGE_M && trip == b) return null
        val stop = StagePlanner.stopAt(path, at, offsetM(trip.id))
        val (before, after) = trip.passages(path, at)
        return if (trip == a) {
            listOf(a.withPlaces(listOf(a.places.first()) + before + stop), b.withPlaces(listOf(stop) + after + b.places.drop(1)))
        } else {
            listOf(a.withPlaces(a.places.dropLast(1) + before + stop), b.withPlaces(listOf(stop) + after + b.places.last()))
        }
    }

    /** Lieux de passage de l'étape, avant et après [distanceM]. */
    private fun Trip.passages(path: TrackPath, distanceM: Double): Pair<List<Place>, List<Place>> {
        val at = path.distancesOf(places.map { it.position })
        return (1 until places.lastIndex).partition { at[it] < distanceM }.let { (a, b) -> a.map(places::get) to b.map(places::get) }
    }

    /** Endroit d'une étape touché longuement : son rang, et la distance depuis le départ du voyage. */
    fun locate(position: LatLon): Pair<Int, Double>? {
        val s = _state.value
        val id = s.nearest(position) ?: return null
        val at = s.paths.getValue(id).nearest(position) ?: return null
        return s.trips.indexOfFirst { it.id == id } to s.offsetM(id) + at
    }

    /** Termine une étape à cet endroit du tracé, et en commence une autre. */
    fun cut(position: LatLon) {
        val s = _state.value
        val trip = s.nearest(position)?.let { id -> s.trips.find { it.id == id } } ?: return
        val path = s.paths[trip.id] ?: return
        val track = tracks[trip.id] ?: return
        val at = path.nearest(position) ?: return
        if (trip.imported) return refuse("Une étape importée d'un fichier ne se coupe pas.")
        if (at < MIN_STAGE_M || path.lengthM - at < MIN_STAGE_M) return refuse("C'est trop près d'un arrêt pour couper.")
        val stop = StagePlanner.stopAt(path, at, s.offsetM(trip.id))
        val (before, after) = trip.passages(path, at)
        change("Étape coupée en deux.") { trips ->
            val places = listOf(trip.places.first()) + before + stop
            val first = trip.withPlaces(places).copy(arrival = StopKind.FIXED, summary = router.summary(trip, track.slice(path, 0.0, at)))
            val rest = listOf(stop) + after + trip.places.last()
            val second = trip.copy(id = 0, note = "", places = rest, name = stageName(rest), summary = router.summary(trip, track.slice(path, at, path.lengthM)))
            trips.flatMap { if (it.id == trip.id) listOf(first, second) else listOf(it) }
        }
    }

    /** Réunit les deux étapes que sépare l'arrêt. Un lieu de passage choisi reste sur le parcours. */
    fun removeStop(marker: Long) {
        val (a, b) = _state.value.around(marker) ?: return
        if (a.imported || b.imported) return refuse("Une étape importée d'un fichier ne se réunit pas à une autre.")
        val via = if (a.arrival == StopKind.VIA) listOf(a.places.last()) else emptyList()
        change("Étapes réunies.") { trips ->
            val places = a.places.dropLast(1) + via + b.places.drop(1)
            val note = listOf(a.note, b.note).filter { it.isNotEmpty() }.joinToString("\n")
            val merged = router.recomputed(a.copy(places = places, name = stageName(places), note = note, arrival = b.arrival))
            trips.mapNotNull { if (it.id == a.id) merged else it.takeIf { t -> t.id != b.id } }
        }
    }

    /** Fixe un arrêt, ou laisse le prochain découpage en choisir un autre. */
    fun setFixed(marker: Long, fixed: Boolean) {
        val (a, _) = _state.value.around(marker) ?: return
        viewModelScope.launch { store.setArrival(a.id, if (fixed) StopKind.FIXED else StopKind.VIA) }
    }

    /** Tracé tiré de [from] à [to] : l'étape passe par ce nouvel endroit. */
    fun pull(from: LatLon, to: LatLon) {
        val s = _state.value
        val trip = s.nearest(from)?.let { id -> s.trips.find { it.id == id } } ?: return
        val path = s.paths[trip.id] ?: return
        val at = path.nearest(from) ?: return
        if (trip.imported) return refuse("Une étape importée d'un fichier ne se modifie pas.")
        if (trip.places.size >= Stops.MAX) return refuse("${Stops.MAX} points au plus par étape.")
        val (before, after) = trip.passages(path, at)
        change("Étape modifiée.") { trips ->
            val ready = router.recomputed(trip.copy(places = listOf(trip.places.first()) + before + mapPlace(to) + after + trip.places.last()))
            trips.map { if (it.id == trip.id) ready else it }
        }
    }

    private fun refuse(message: String) = _state.update { it.copy(message = message, undo = emptyList(), revision = it.revision + 1) }

    /** Enregistre toutes les étapes que renvoie [build], ou aucune si un calcul échoue. */
    private fun change(done: String, moving: Pair<Long, LatLon>? = null, build: suspend (List<Trip>) -> List<Trip>) {
        val s = _state.value
        val journeyId = s.journey?.id ?: return
        if (s.busy) return
        _state.update { it.copy(busy = true, moving = moving, undo = emptyList(), message = null) }
        moveJob = viewModelScope.launch {
            try {
                val stages = namer.name(build(s.trips))
                withContext(NonCancellable) { store.replaceStages(journeyId, stages) }
                val saved = store.journeys.first().find { it.id == journeyId }
                // Rien n'a changé, par exemple si aucune commune n'a été trouvée.
                if (stages == s.trips) {
                    _state.update { it.copy(message = "Aucun changement. Vérifiez la connexion, puis réessayez.") }
                } else {
                    _state.update { it.copy(journey = saved, undo = s.trips, done = done) }
                }
            } catch (e: TripRouteException) {
                _state.update { it.copy(message = "Rien n'a été changé. ${e.message.orEmpty()}") }
            }
            _state.update { it.copy(moving = null, busy = false, revision = it.revision + 1) }
        }
    }

    /** Remet les étapes comme avant le dernier changement. */
    fun undo() {
        val s = _state.value
        val journeyId = s.journey?.id ?: return
        if (s.undo.isEmpty() || s.busy) return
        _state.update { it.copy(undo = emptyList()) }
        viewModelScope.launch { store.replaceStages(journeyId, s.undo) }
    }

    /** Après un autre changement (remarque, ordre…), « Annuler » l'effacerait aussi. */
    fun forgetUndo() = _state.update { it.copy(undo = emptyList()) }

    /** Un second appui sur la même étape revient à l'ensemble. */
    fun toggle(tripId: Long) = _state.update { it.copy(selected = tripId.takeIf { id -> id != it.selected }) }

    fun clearSelection() = _state.update { it.copy(selected = null) }

    private companion object {
        /** Une étape plus courte serait sans doute une erreur de doigt. */
        const val MIN_STAGE_M = 500.0
    }
}
