package fr.bifurk.data.trips

import fr.bifurk.analysis.RouteAnalyzer
import fr.bifurk.data.export.GpxFile
import fr.bifurk.data.poi.PoiStore
import fr.bifurk.data.routing.ProfileCatalog
import fr.bifurk.data.routing.RoutingEngine
import fr.bifurk.data.routing.RoutingException
import fr.bifurk.data.settings.ConsentStore
import fr.bifurk.data.settings.PoiPreferencesStore
import fr.bifurk.gpx.GpxWriter
import fr.bifurk.gpx.gpxFileName
import fr.bifurk.model.Journey
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.Trip
import fr.bifurk.model.TripSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

/** Export impossible ; le message s'adresse à l'utilisateur. */
class JourneyExportException(message: String) : IOException(message)

/** Prépare les fichiers GPX d'un voyage, un par trajet, numérotés pour rester dans l'ordre. */
class JourneyExporter @Inject constructor(
    private val trips: TripStore,
    private val engine: RoutingEngine,
    private val catalog: ProfileCatalog,
    private val analyzer: RouteAnalyzer,
    private val consents: ConsentStore,
    private val poiStore: PoiStore,
    private val poiPreferences: PoiPreferencesStore,
) {
    /** Les points d'intérêt peuvent être ajoutés : leur fichier est sur le téléphone. */
    suspend fun canAddPois(): Boolean = poiStore.age() != null

    /**
     * Tout ou rien : un voyage auquel il manque une étape se remarquerait trop tard.
     *
     * @param withPois ajoute les points d'intérêt des catégories et de la distance réglées ;
     * @param onProgress reçoit le nombre de trajets prêts.
     * @throws JourneyExportException si un trajet ne peut pas être calculé.
     */
    suspend fun export(journey: Journey, withPois: Boolean, onProgress: (Int) -> Unit = {}): List<GpxFile> {
        val digits = journey.trips.size.toString().length.coerceAtLeast(2)
        val settings = poiPreferences.poiPreferences.first()
        val categories = poiStore.categories.filter { it.id !in settings.hidden }.toSet()
        return journey.trips.mapIndexed { i, trip ->
            val track = track(trip)
            val pois = if (withPois) poiStore.around(track.points, settings.radiusM, categories).map { it.poi } else emptyList()
            val name = "${journey.name.take(MAX_JOURNEY_NAME).trim()} ${(i + 1).toString().padStart(digits, '0')} – ${trip.name}"
            val content = withContext(Dispatchers.Default) { GpxWriter.write(name, track.points, trip.places, pois = pois) }
            onProgress(i + 1)
            GpxFile(gpxFileName(name), content)
        }
    }

    /** Tracé importé, ou variante enregistrée avec le trajet ; déjà calculée récemment, elle vient du cache. */
    private suspend fun track(trip: Trip): RoutedTrack {
        fun fail(reason: String): Nothing = throw JourneyExportException("« ${trip.name} » : $reason")
        if (trip.imported) return trips.track(trip.id) ?: fail("le tracé importé est illisible.")
        if (!consents.consents.first().routing) fail("le calcul en ligne est désactivé. Activez-le dans les réglages.")
        val variant = catalog.variants.find { it.id == trip.summary?.variantId } ?: catalog.variants.first()
        val bike = catalog.bikes.find { it.id == trip.bikeId } ?: catalog.defaultBike
        val profile = catalog.resolve(variant, bike)
        val track = try {
            engine.route(RouteRequest(trip.places.map { it.position }, profile.name, profile.overrides))
        } catch (e: RoutingException) {
            fail(e.message.orEmpty())
        }
        if (track.points.isEmpty()) fail("le serveur a renvoyé un tracé vide.")
        // Un trajet jamais calculé reçoit ses chiffres au passage.
        if (trip.summary == null) {
            val stats = analyzer.analyze(track, catalog.speeds(bike))
            trips.setSummary(trip.id, TripSummary(variant.id, stats.distanceM, stats.durationS, stats.elevation?.ascentM))
        }
        return track
    }

    private companion object {
        /** Laisse de la place au nom du trajet, car celui du fichier est limité. */
        const val MAX_JOURNEY_NAME = 30
    }
}
