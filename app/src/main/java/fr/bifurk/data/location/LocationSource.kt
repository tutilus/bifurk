package fr.bifurk.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import fr.bifurk.model.LatLon
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Position actuelle, demandée ponctuellement. Elle reste sur le téléphone. */
interface LocationSource {
    /** @throws LocationException si la position ne peut pas être obtenue, avec un message prêt à afficher. */
    suspend fun current(): LatLon
}

class LocationException(message: String) : Exception(message)

/** `LocationManager` du système : pas de dépendance aux services Google. */
class SystemLocationSource @Inject constructor(@ApplicationContext private val context: Context) : LocationSource {
    private val manager = context.getSystemService(LocationManager::class.java)

    @SuppressLint("MissingPermission") // vérifiée au début
    override suspend fun current(): LatLon {
        val fine = granted(Manifest.permission.ACCESS_FINE_LOCATION)
        if (!fine && !granted(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            throw LocationException("Autorisez la localisation pour Bifurk dans les réglages d'Android.")
        }
        if (!LocationManagerCompat.isLocationEnabled(manager)) {
            throw LocationException("La localisation du téléphone est désactivée.")
        }
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            // Avant Android 12, le GPS exige la localisation précise.
            if (fine) add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
        }.filter { it in manager.allProviders && manager.isProviderEnabled(it) }

        providers.mapNotNull(manager::getLastKnownLocation).filter { it.ageMs() < RECENT_MS }
            .minByOrNull { it.accuracy }?.let { return it.toLatLon() }
        return firstFix(providers)?.toLatLon()
            ?: throw LocationException("Position introuvable. Réessayez à l'extérieur ou près d'une fenêtre.")
    }

    /** Interroge toutes les sources à la fois et garde la première réponse. */
    @SuppressLint("MissingPermission")
    private suspend fun firstFix(providers: List<String>): Location? {
        val signal = CancellationSignal()
        val answers = Channel<Location?>(Channel.UNLIMITED)
        try {
            providers.forEach { provider ->
                LocationManagerCompat.getCurrentLocation(manager, provider, signal, ContextCompat.getMainExecutor(context)) {
                    answers.trySend(it)
                }
            }
            return withTimeoutOrNull(TIMEOUT_MS) {
                repeat(providers.size) { answers.receive()?.let { return@withTimeoutOrNull it } }
                null
            }
        } finally {
            signal.cancel()
        }
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun Location.ageMs() = (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1_000_000
    private fun Location.toLatLon() = LatLon(latitude, longitude)

    private companion object {
        const val RECENT_MS = 60_000L
        const val TIMEOUT_MS = 25_000L
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class LocationModule {
    @Binds
    abstract fun bindLocationSource(source: SystemLocationSource): LocationSource
}
