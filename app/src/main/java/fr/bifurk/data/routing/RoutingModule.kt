package fr.bifurk.data.routing

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import fr.bifurk.data.settings.RoutingServerStore
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RoutingModule {
    @Provides
    @Singleton
    fun provideRoutingEngine(client: OkHttpClient, json: Json, settings: RoutingServerStore): RoutingEngine =
        RemoteBRouterEngine(client, json, settings)

    /** Deux petits fichiers embarqués (copiés de `profiles/` au build), lus une seule fois. */
    @Provides
    @Singleton
    fun provideProfileCatalog(@ApplicationContext context: Context, json: Json): ProfileCatalog {
        fun asset(name: String) = context.assets.open("profiles/$name").bufferedReader().use { it.readText() }
        return ProfileCatalog.parse(json, asset("catalog.json"), asset("bikes.json"))
    }
}
