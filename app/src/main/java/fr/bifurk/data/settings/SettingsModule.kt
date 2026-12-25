package fr.bifurk.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SettingsModule {
    @Provides
    @Singleton
    fun providePreferences(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("settings") }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SettingsBindings {
    @Binds
    abstract fun bindConsentStore(repository: SettingsRepository): ConsentStore

    @Binds
    abstract fun bindBikeStore(repository: SettingsRepository): BikeStore

    @Binds
    abstract fun bindRoutingServerStore(repository: SettingsRepository): RoutingServerStore

    @Binds
    abstract fun bindPoiPreferencesStore(repository: SettingsRepository): PoiPreferencesStore
}
