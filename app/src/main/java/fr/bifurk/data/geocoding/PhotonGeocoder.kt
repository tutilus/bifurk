package fr.bifurk.data.geocoding

import fr.bifurk.data.net.await
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale

/**
 * Géocodage par [Photon](https://github.com/komoot/photon) (données OSM). L'URL de base est
 * configurable : instance publique pendant le développement, auto-hébergée plus tard.
 */
class PhotonGeocoder(
    private val client: OkHttpClient,
    private val json: Json,
    baseUrl: String,
) : Geocoder {
    private val endpoint = baseUrl.trimEnd('/').plus("/api").toHttpUrl()

    // Tout l'échange, lecture du corps comprise, se fait hors du fil principal.
    override suspend fun search(query: String, near: LatLon?, limit: Int): List<Place> =
        withContext(Dispatchers.IO) { fetch(query, near, limit) }

    private suspend fun fetch(query: String, near: LatLon?, limit: Int): List<Place> {
        val url = endpoint.newBuilder()
            .addQueryParameter("q", query.trim())
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("lang", "fr")
            .apply {
                // Deux décimales, soit environ 1 km : assez pour trier les résultats, sans donner l'endroit exact.
                if (near != null) {
                    addQueryParameter("lat", "%.2f".format(Locale.ROOT, near.lat))
                    addQueryParameter("lon", "%.2f".format(Locale.ROOT, near.lon))
                }
            }
            .build()
        client.newCall(Request.Builder().url(url).get().build()).await().use { response ->
            if (!response.isSuccessful) throw GeocodingException("Photon a répondu ${response.code}")
            val body = response.body?.string() ?: throw GeocodingException("Réponse vide")
            return try {
                json.decodeFromString(PhotonResponse.serializer(), body).toPlaces()
            } catch (e: SerializationException) {
                throw GeocodingException("Réponse illisible", e)
            } catch (e: IllegalArgumentException) {
                throw GeocodingException("Réponse illisible", e)
            }
        }
    }
}
