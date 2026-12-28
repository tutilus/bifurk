package fr.bifurk.data.routing

import fr.bifurk.data.net.await
import fr.bifurk.data.settings.RoutingServerStore
import fr.bifurk.data.settings.ServerUrlCheck
import fr.bifurk.data.settings.checkServerUrl
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RoutedTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Calcul sur un brouter-server distant (GeoJSON). L'adresse et la clé sont lues dans les réglages à
 * chaque calcul. La clé part en authentification HTTP Basic (utilisateur [AUTH_USER]), que Traefik
 * vérifie nativement ; elle n'est jamais mise dans l'URL ni écrite dans les journaux.
 */
class RemoteBRouterEngine(
    client: OkHttpClient,
    private val json: Json,
    private val settings: RoutingServerStore,
) : RoutingEngine {
    // Un calcul long peut prendre plusieurs dizaines de secondes (maxRunningTime du serveur : 60 s).
    private val client = client.newBuilder().readTimeout(90, TimeUnit.SECONDS).build()

    // Tout l'échange, lecture du corps comprise, se fait hors du fil principal.
    override suspend fun route(request: RouteRequest): RoutedTrack = withContext(Dispatchers.IO) { fetch(request) }

    private suspend fun fetch(request: RouteRequest): RoutedTrack {
        val server = settings.routingServer.first()
        if (!server.isConfigured) throw RoutingException.NotConfigured("Aucun serveur de routage n'est réglé.")
        val base = when (val check = checkServerUrl(server.url)) {
            is ServerUrlCheck.Valid -> check.url
            is ServerUrlCheck.Invalid -> throw RoutingException.NotConfigured(check.reason)
        }
        val http = Request.Builder().url(routeUrl(base, request)).get().apply {
            if (server.apiKey.isNotEmpty()) header("Authorization", Credentials.basic(AUTH_USER, server.apiKey))
        }.build()

        val response = try {
            client.newCall(http).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw RoutingException.Network(e)
        }
        response.use {
            val body = try {
                it.body?.string().orEmpty()
            } catch (e: IOException) {
                throw RoutingException.Network(e)
            }
            when {
                it.code == 401 || it.code == 403 -> throw RoutingException.Unauthorized()
                it.isSuccessful -> return try {
                    BRouterGeoJson.parse(json, body)
                } catch (e: SerializationException) {
                    throw RoutingException.Server("Réponse illisible du serveur de routage.")
                } catch (e: IllegalArgumentException) {
                    throw RoutingException.Server("Réponse illisible du serveur de routage.")
                } catch (e: NullPointerException) {
                    throw RoutingException.Server("Réponse illisible du serveur de routage.")
                }
                else -> throw serverError(it.code, body)
            }
        }
    }

    companion object {
        const val AUTH_USER = "bifurk"

        internal fun routeUrl(base: HttpUrl, request: RouteRequest): HttpUrl {
            val lonlats = request.waypoints.joinToString("|") { "%.6f,%.6f".format(Locale.ROOT, it.lon, it.lat) }
            return base.newBuilder()
                .addPathSegment("brouter")
                .addQueryParameter("lonlats", lonlats)
                .addQueryParameter("profile", request.profile)
                .addQueryParameter("alternativeidx", "0")
                .addQueryParameter("format", "geojson")
                .apply { request.overrides.toSortedMap().forEach { (k, v) -> addQueryParameter("profile:$k", v) } }
                .build()
        }

        /** Traduit les erreurs en texte brut de brouter-server. */
        internal fun serverError(code: Int, body: String): RoutingException {
            val text = body.trim().take(200)
            return when {
                code == 429 -> RoutingException.TooManyRequests()
                text.contains("datafile") && text.contains("not found") ->
                    RoutingException.OutOfArea(text.substringAfter("datafile ").substringBefore(" not found"))
                text.contains("not mapped") -> RoutingException.OutOfArea("point trop loin d'une voie connue")
                // Profil absent : brouter-server répond 500 sans aucun texte.
                text.isEmpty() && code == 500 -> RoutingException.Server(
                    "Le serveur de routage a échoué sans explication (500). Vérifiez que les profils de Bifurk y sont installés.",
                )
                text.isEmpty() -> RoutingException.Server("Le serveur de routage a répondu par une erreur ($code).")
                else -> RoutingException.Server("Erreur du serveur de routage : $text")
            }
        }
    }
}
