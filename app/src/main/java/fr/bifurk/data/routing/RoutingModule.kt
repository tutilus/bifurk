package fr.bifurk.data.routing

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import fr.bifurk.data.db.CachedRouteDao
import fr.bifurk.data.settings.RoutingServerStore
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Qualifier
import javax.inject.Singleton

/** Moteur sans cache : chaque appel interroge le serveur (test de connexion des réglages). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DirectEngine

@Module
@InstallIn(SingletonComponent::class)
object RoutingModule {
    @Provides
    @Singleton
    @DirectEngine
    fun provideDirectEngine(client: OkHttpClient, json: Json, settings: RoutingServerStore): RoutingEngine =
        RemoteBRouterEngine(client, json, settings)

    @Provides
    @Singleton
    fun provideRoutingEngine(
        @ApplicationContext context: Context,
        @DirectEngine engine: RoutingEngine,
        routes: CachedRouteDao,
        settings: RoutingServerStore,
    ): RoutingEngine {
        val versions = ConcurrentHashMap<String, String>()
        return CachingRoutingEngine(engine, RoomRouteCache(routes), settings, profileVersion = { profile ->
            versions.getOrPut(profile) {
                CachingRoutingEngine.sha256(context.assets.open("profiles/$profile.brf").bufferedReader().use { it.readText() })
            }
        })
    }

    /** Deux petits fichiers embarqués (copiés de `profiles/` au build), lus une seule fois. */
    @Provides
    @Singleton
    fun provideProfileCatalog(@ApplicationContext context: Context, json: Json): ProfileCatalog {
        fun asset(name: String) = context.assets.open("profiles/$name").bufferedReader().use { it.readText() }
        return ProfileCatalog.parse(json, asset("catalog.json"), asset("bikes.json"))
    }
}
