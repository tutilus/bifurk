package fr.bifurk.data.trips

import fr.bifurk.analysis.RouteAnalyzer
import fr.bifurk.data.routing.ProfileCatalog
import fr.bifurk.data.routing.RoutingEngine
import fr.bifurk.data.routing.RoutingException
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.model.BikeType
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RouteVariant
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.Trip
import fr.bifurk.model.TripSummary
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject

/** Tracé introuvable ; le message nomme le trajet et s'adresse à l'utilisateur. */
class TripRouteException(message: String) : IOException(message)

/** Retrouve le tracé d'un trajet enregistré, sans l'afficher : pour exporter un voyage ou le voir en entier. */
class TripRouter @Inject constructor(
    private val trips: TripStore,
    private val engine: RoutingEngine,
    private val catalog: ProfileCatalog,
    private val analyzer: RouteAnalyzer,
    private val consents: ConsentStore,
) {
    /**
     * Tracé importé, ou variante enregistrée avec le trajet ; déjà calculée récemment, elle vient du cache.
     * @throws TripRouteException si le tracé est illisible ou ne peut pas être calculé.
     */
    suspend fun track(trip: Trip): RoutedTrack {
        if (trip.imported) return trips.track(trip.id) ?: trip.fail("le tracé importé est illisible.")
        val (track, summary) = compute(trip)
        // Un trajet jamais calculé reçoit ses chiffres au passage.
        if (trip.summary == null) trips.setSummary(trip.id, summary)
        return track
    }

    /**
     * Trajet avec les chiffres de ses points actuels, pour son vélo et sa variante. Rien n'est enregistré.
     * @throws TripRouteException si le tracé ne peut pas être calculé.
     */
    suspend fun recomputed(trip: Trip): Trip = trip.copy(summary = compute(trip).second)

    /** Chiffres d'une portion [part] du tracé de [trip], sans nouveau calcul. */
    fun summary(trip: Trip, part: RoutedTrack): TripSummary = summary(part, variant(trip), bike(trip))

    private fun variant(trip: Trip) = catalog.variants.find { it.id == trip.summary?.variantId } ?: catalog.variants.first()

    private fun bike(trip: Trip) = catalog.bikes.find { it.id == trip.bikeId } ?: catalog.defaultBike

    private fun summary(track: RoutedTrack, variant: RouteVariant, bike: BikeType): TripSummary {
        val stats = analyzer.analyze(track, catalog.speeds(bike))
        return TripSummary(variant.id, stats.distanceM, stats.durationS, stats.elevation?.ascentM)
    }

    private fun Trip.fail(reason: String): Nothing = throw TripRouteException("« $name » : $reason")

    private suspend fun compute(trip: Trip): Pair<RoutedTrack, TripSummary> {
        if (!consents.consents.first().routing) trip.fail("le calcul en ligne est désactivé. Activez-le dans les réglages.")
        val variant = variant(trip)
        val bike = bike(trip)
        val profile = catalog.resolve(variant, bike)
        val track = try {
            engine.route(RouteRequest(trip.places.map { it.position }, profile.name, profile.overrides))
        } catch (e: RoutingException) {
            trip.fail(e.message.orEmpty())
        }
        if (track.points.isEmpty()) trip.fail("le serveur a renvoyé un tracé vide.")
        return track to summary(track, variant, bike)
    }
}
