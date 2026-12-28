package fr.bifurk.data.trips

import fr.bifurk.data.export.GpxFile
import fr.bifurk.data.poi.PoiStore
import fr.bifurk.data.settings.PoiPreferencesStore
import fr.bifurk.gpx.GpxOptions
import fr.bifurk.gpx.GpxWriter
import fr.bifurk.gpx.gpxFileName
import fr.bifurk.gpx.hideStays
import fr.bifurk.model.Journey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Prépare les fichiers GPX d'un voyage, un par trajet, numérotés pour rester dans l'ordre. */
class JourneyExporter @Inject constructor(
    private val router: TripRouter,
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
     * @param withStays ajoute les logements et les bivouacs.
     * @throws TripRouteException si un trajet ne peut pas être calculé.
     */
    suspend fun export(journey: Journey, withPois: Boolean, withStays: Boolean = false, onProgress: (Int) -> Unit = {}): List<GpxFile> {
        val digits = journey.trips.size.toString().length.coerceAtLeast(2)
        val settings = poiPreferences.poiPreferences.first()
        val categories = poiStore.categories.filter { it.id !in settings.hidden }.toSet()
        return journey.trips.mapIndexed { i, trip ->
            val track = router.track(trip)
            val pois = if (withPois) poiStore.around(track.points, settings.radiusM, categories).map { it.poi } else emptyList()
            val name = "${journey.name.take(MAX_JOURNEY_NAME).trim()} ${(i + 1).toString().padStart(digits, '0')} – ${if (withStays) trip.name else hideStays(trip.name, trip.places)}"
            val content = withContext(Dispatchers.Default) { GpxWriter.write(name, track.points, trip.places, GpxOptions(stays = withStays), pois = pois) }
            onProgress(i + 1)
            GpxFile(gpxFileName(name), content)
        }
    }

    private companion object {
        /** Laisse de la place au nom du trajet, car celui du fichier est limité. */
        const val MAX_JOURNEY_NAME = 30
    }
}
