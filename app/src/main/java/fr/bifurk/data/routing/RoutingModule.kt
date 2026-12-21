package fr.bifurk.data.routing

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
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
}
