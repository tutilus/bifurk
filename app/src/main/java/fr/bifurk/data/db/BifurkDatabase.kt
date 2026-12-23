package fr.bifurk.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Database(entities = [TripEntity::class, WaypointEntity::class, CachedRouteEntity::class], version = 1)
abstract class BifurkDatabase : RoomDatabase() {
    abstract fun trips(): TripDao
    abstract fun cachedRoutes(): CachedRouteDao
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    // Pas de migration destructive : la base contient les trajets de l'utilisateur.
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): BifurkDatabase =
        Room.databaseBuilder(context, BifurkDatabase::class.java, "bifurk.db").build()

    @Provides
    fun provideTripDao(database: BifurkDatabase): TripDao = database.trips()

    @Provides
    fun provideCachedRouteDao(database: BifurkDatabase): CachedRouteDao = database.cachedRoutes()
}
