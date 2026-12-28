package fr.bifurk.data.trips

import fr.bifurk.analysis.StagePlanner
import fr.bifurk.data.geocoding.Geocoder
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.Trip
import fr.bifurk.ui.format.formatPosition
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Donne aux arrêts d'un voyage le nom de leur commune, si l'utilisateur l'accepte. Un échec laisse le nom provisoire. */
@Singleton
class StopNamer @Inject constructor(private val geocoder: Geocoder, private val consents: ConsentStore) {
    /** Positions arrondies comme elles sont envoyées : une seule demande par endroit. */
    private val known = mutableMapOf<String, String>()

    suspend fun town(position: LatLon): String? {
        if (!consents.consents.first().stopNames) return null
        val key = "%.2f %.2f".format(Locale.ROOT, position.lat, position.lon)
        known[key]?.let { return it }
        val name = try {
            withTimeoutOrNull(TIMEOUT_MS) { geocoder.town(position) }
        } catch (_: IOException) {
            null
        }
        return name?.also { known[key] = it }
    }

    /** Nomme les arrêts entre deux étapes ; les lieux déjà nommés ne changent pas et ne sont pas envoyés. */
    suspend fun name(stages: List<Trip>): List<Trip> {
        val named = stages.toMutableList()
        for (i in 0 until stages.lastIndex) {
            val stop = named[i].places.last()
            if (!stop.isUnnamed || !StagePlanner.joined(named[i], named[i + 1])) continue
            val place = stop.named(town(stop.position) ?: continue)
            named[i] = named[i].withPlaces(named[i].places.dropLast(1) + place)
            named[i + 1] = named[i + 1].withPlaces(listOf(place) + named[i + 1].places.drop(1))
        }
        return named
    }

    private companion object {
        const val TIMEOUT_MS = 4_000L
    }
}

/** Nom provisoire donné par Bifurk : « Arrêt au km 52 » ou « Point 47.3668, 3.5915 ». */
val Place.isUnnamed: Boolean get() = stay == null && (title == "Point ${formatPosition(position)}" || STOP_AT.matches(title))

private val STOP_AT = Regex("Arrêt au km \\d+")

/** Garde le nom provisoire en détail : il situe l'arrêt sur le parcours. */
fun Place.named(name: String): Place = copy(title = name, detail = title)

/** Nom proposé pour une étape. */
fun stageName(places: List<Place>) = "${places.first().title} – ${places.last().title}"

/** Change les points ; un nom proposé par Bifurk suit, un nom choisi reste. */
fun Trip.withPlaces(places: List<Place>) =
    copy(places = places, name = if (name == stageName(this.places)) stageName(places) else name)
