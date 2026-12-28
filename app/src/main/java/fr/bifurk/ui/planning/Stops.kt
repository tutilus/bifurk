package fr.bifurk.ui.planning

import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import kotlin.math.cos
import kotlin.math.hypot

enum class StopRole { START, STEP, END }

/** Point du trajet ; [place] est `null` tant qu'il n'est pas choisi. L'[id] reste stable quand l'ordre change. */
data class Stop(val id: Long, val place: Place? = null)

/** Départ, étapes et arrivée, dans l'ordre. Toujours au moins deux points ; immuable. */
data class Stops(val items: List<Stop> = listOf(Stop(0), Stop(1)), private val nextId: Long = 2, val max: Int = MAX) {
    init {
        require(items.size >= 2) { "il faut au moins un départ et une arrivée" }
    }

    val start get() = items.first()
    val end get() = items.last()
    val canAdd get() = items.size < max

    operator fun get(id: Long): Stop? = items.find { it.id == id }

    fun role(id: Long): StopRole = when (id) {
        start.id -> StopRole.START
        end.id -> StopRole.END
        else -> StopRole.STEP
    }

    /** Numéro affiché d'une étape : 1 pour la première après le départ. */
    fun number(id: Long): Int = items.indexOfFirst { it.id == id }

    /** Positions à relier, ou `null` si le départ ou l'arrivée manque. Une étape vide est ignorée. */
    fun waypoints(): List<LatLon>? =
        if (start.place == null || end.place == null) null else items.mapNotNull { it.place?.position }

    fun set(id: Long, place: Place?) = copy(items = items.map { if (it.id == id) it.copy(place = place) else it })

    /** Ajoute une étape vide juste avant l'arrivée ; son identifiant est celui de l'avant-dernier point. */
    fun addStep(): Stops = if (canAdd) insert(items.lastIndex, null) else this

    /** Retire une étape. Avec deux points seulement, le point est vidé : il en faut toujours deux. */
    fun remove(id: Long): Stops = if (items.size > 2) copy(items = items.filter { it.id != id }) else set(id, null)

    fun move(from: Int, to: Int): Stops {
        if (from !in items.indices || to !in items.indices || from == to) return this
        return copy(items = items.toMutableList().apply { add(to, removeAt(from)) })
    }

    fun reversed() = copy(items = items.reversed())

    /**
     * Place un point choisi sur la carte : départ s'il manque, sinon arrivée, sinon nouvelle étape là où
     * elle allonge le moins le trajet (à vol d'oiseau).
     */
    fun addFromMap(place: Place): Stops {
        if (start.place == null) return set(start.id, place)
        if (end.place == null) return set(end.id, place)
        if (!canAdd) return this
        val known = items.withIndex().filter { it.value.place != null }
        val (_, next) = known.zipWithNext().minBy { (a, b) ->
            val pa = a.value.place!!.position
            val pb = b.value.place!!.position
            distance(pa, place.position) + distance(place.position, pb) - distance(pa, pb)
        }
        return insert(next.index, place)
    }

    /** Ajoute une étape juste avant le point [id]. */
    fun insertBefore(id: Long, place: Place): Stops {
        val index = items.indexOfFirst { it.id == id }
        return if (canAdd && index > 0) insert(index, place) else this
    }

    private fun insert(index: Int, place: Place?) =
        Stops(items.toMutableList().apply { add(index, Stop(nextId, place)) }, nextId + 1, max)

    companion object {
        /** Points dans l'ordre, `null` pour un point à choisir ; complété à deux. On n'en ajoute plus au-delà de [max]. */
        fun of(places: List<Place?>, max: Int = MAX): Stops {
            val all = (places + List((2 - places.size).coerceAtLeast(0)) { null })
            return Stops(all.mapIndexed { i, place -> Stop(i.toLong(), place) }, all.size.toLong(), max)
        }

        /** Départ et arrivée compris. */
        const val MAX = 10

        /** Pour un voyage entier : ses étapes se partagent les points. */
        const val MAX_JOURNEY = 30

        /** Distance approchée, en degrés de latitude : suffit pour comparer des détours. */
        private fun distance(a: LatLon, b: LatLon) =
            hypot(a.lat - b.lat, (a.lon - b.lon) * cos(Math.toRadians((a.lat + b.lat) / 2)))
    }
}
