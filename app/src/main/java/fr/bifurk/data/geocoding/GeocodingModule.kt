package fr.bifurk.data.geocoding

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import fr.bifurk.BuildConfig
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object GeocodingModule {
    @Provides
    @Singleton
    fun provideGeocoder(client: OkHttpClient, json: Json): Geocoder =
        PhotonGeocoder(client, json, BuildConfig.PHOTON_URL)
}
