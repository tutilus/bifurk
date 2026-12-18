package fr.bifurk

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import org.maplibre.android.MapLibre

@HiltAndroidApp
class BifurkApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Initialisation de MapLibre, sans clé d'API (tuiles ouvertes).
        MapLibre.getInstance(this)
    }
}
