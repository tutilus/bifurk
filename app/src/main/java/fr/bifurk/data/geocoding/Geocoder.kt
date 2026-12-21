package fr.bifurk.data.geocoding

import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import java.io.IOException

/** Recherche d'adresse. Toute implémentation en ligne n'est appelée qu'avec le consentement « géocodage ». */
interface Geocoder {
    /**
     * @param near position qui oriente les résultats (centre de la carte), facultative.
     * @throws GeocodingException si le service répond en erreur, [IOException] si le réseau échoue.
     */
    suspend fun search(query: String, near: LatLon? = null, limit: Int = DEFAULT_LIMIT): List<Place>

    companion object {
        const val DEFAULT_LIMIT = 6
    }
}

/** Le service de géocodage a répondu, mais par une erreur (code HTTP ou réponse illisible). */
class GeocodingException(message: String, cause: Throwable? = null) : IOException(message, cause)
