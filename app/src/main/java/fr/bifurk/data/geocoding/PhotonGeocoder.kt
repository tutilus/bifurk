package fr.bifurk.data.geocoding

import fr.bifurk.data.net.await
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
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
    private val reverse = baseUrl.trimEnd('/').plus("/reverse").toHttpUrl()

    // Tout l'échange, lecture du corps comprise, se fait hors du fil principal.
    override suspend fun search(query: String, near: LatLon?, limit: Int): List<Place> =
        withContext(Dispatchers.IO) { fetch(query, near, limit) }

    override suspend fun town(position: LatLon): String? = withContext(Dispatchers.IO) {
        val url = reverse.newBuilder()
            .addQueryParameter("lang", "fr")
            .addQueryParameter("limit", "1")
            .addQueryParameter("layer", "city")
            .addQueryParameter("radius", "10")
            .addPosition(position)
            .build()
        places(url).firstOrNull()?.title
    }

    /** Deux décimales, soit environ 1 km : assez pour situer, sans donner l'endroit exact. */
    private fun HttpUrl.Builder.addPosition(p: LatLon) = this
        .addQueryParameter("lat", "%.2f".format(Locale.ROOT, p.lat))
        .addQueryParameter("lon", "%.2f".format(Locale.ROOT, p.lon))

    private suspend fun fetch(query: String, near: LatLon?, limit: Int): List<Place> {
        val url = endpoint.newBuilder()
            .addQueryParameter("q", query.trim())
            .addQueryParameter("limit", limit.toString())
            .addQueryParameter("lang", "fr")
            .apply { if (near != null) addPosition(near) }
            .build()
        return places(url)
    }

    private suspend fun places(url: HttpUrl): List<Place> {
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
