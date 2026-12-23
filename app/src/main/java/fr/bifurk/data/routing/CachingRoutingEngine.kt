package fr.bifurk.data.routing

import android.database.SQLException
import fr.bifurk.data.db.CachedRouteDao
import fr.bifurk.data.db.CachedRouteEntity
import fr.bifurk.data.settings.RoutingServerStore
import fr.bifurk.model.RouteRequest
import fr.bifurk.model.RoutedTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/** @property computedAt date du calcul (ms). */
class CachedTrack(val track: RoutedTrack, val computedAt: Long)

interface RouteCache {
    suspend fun get(key: String): CachedTrack?
    suspend fun put(key: String, track: RoutedTrack, now: Long)
}

/** Une panne de la base ne doit jamais empêcher un calcul : elle équivaut à un cache vide. */
class RoomRouteCache(private val dao: CachedRouteDao) : RouteCache {
    override suspend fun get(key: String): CachedTrack? = withContext(Dispatchers.Default) {
        try {
            dao.find(key)?.let { row ->
                TrackCodec.decode(row.track)?.let {
                    dao.markUsed(key, System.currentTimeMillis())
                    CachedTrack(it, row.computedAt)
                }
            }
        } catch (_: SQLException) {
            null
        }
    }

    override suspend fun put(key: String, track: RoutedTrack, now: Long) = withContext(Dispatchers.Default) {
        try {
            dao.put(CachedRouteEntity(key, TrackCodec.encode(track), computedAt = now, usedAt = now), MAX_ROUTES)
        } catch (_: SQLException) {
            // Le résultat est affiché, il sera seulement recalculé la prochaine fois.
        }
    }

    private companion object {
        /** Environ cinquante trajets de trois variantes. */
        const val MAX_ROUTES = 150
    }
}

/**
 * Évite de recalculer un trajet déjà connu. Un résultat sert pendant [MAX_AGE_MS], car les données du
 * serveur changent chaque semaine ; plus ancien, il ne sert que si le serveur est injoignable, et
 * [RoutedTrack.outdatedSince] le signale.
 *
 * @param profileVersion empreinte d'un profil : le modifier invalide ses résultats.
 */
class CachingRoutingEngine(
    private val engine: RoutingEngine,
    private val cache: RouteCache,
    private val servers: RoutingServerStore,
    private val profileVersion: (String) -> String,
    private val now: () -> Long = System::currentTimeMillis,
) : RoutingEngine {
    override suspend fun route(request: RouteRequest): RoutedTrack {
        val key = key(request)
        val cached = cache.get(key)
        // Une date dans le futur (horloge modifiée) ne prouve pas que le résultat est récent.
        if (cached != null && now() - cached.computedAt in 0..MAX_AGE_MS) return cached.track
        return try {
            engine.route(request).also { cache.put(key, it, now()) }
        } catch (e: RoutingException.Network) {
            cached?.track?.copy(outdatedSince = cached.computedAt) ?: throw e
        }
    }

    private suspend fun key(request: RouteRequest): String = sha256(
        buildString {
            appendLine(servers.routingServer.first().url.trim().trimEnd('/'))
            appendLine(request.profile)
            appendLine(profileVersion(request.profile))
            request.overrides.toSortedMap().forEach { (name, value) -> appendLine("$name=$value") }
            request.waypoints.forEach { appendLine("${it.lat},${it.lon}") }
        },
    )

    companion object {
        const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000

        fun sha256(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
