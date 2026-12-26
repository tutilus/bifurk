package fr.bifurk.data.trips

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import fr.bifurk.data.db.SummaryColumns
import fr.bifurk.data.db.TripDao
import fr.bifurk.data.db.TripEntity
import fr.bifurk.data.db.TripWithWaypoints
import fr.bifurk.data.db.WaypointEntity
import fr.bifurk.data.routing.TrackCodec
import fr.bifurk.model.LatLon
import fr.bifurk.model.Place
import fr.bifurk.model.RoutedTrack
import fr.bifurk.model.Trip
import fr.bifurk.model.TripSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

/** Trajets enregistrés par l'utilisateur, sur ce téléphone seulement. */
interface TripStore {
    /** Le plus récemment enregistré d'abord. */
    val trips: Flow<List<Trip>>

    /** @param track tracé importé, à garder tel quel. @return l'identifiant du nouveau trajet. */
    suspend fun create(name: String, places: List<Place>, bikeId: String, summary: TripSummary?, track: RoutedTrack? = null): Long
    suspend fun replace(id: Long, places: List<Place>, bikeId: String, summary: TripSummary?, track: RoutedTrack? = null)

    /** Tracé importé du trajet ; `null` s'il n'en a pas ou s'il est illisible. */
    suspend fun track(id: Long): RoutedTrack?
    suspend fun setSummary(id: Long, summary: TripSummary)
    suspend fun rename(id: Long, name: String)
    suspend fun delete(id: Long)
}

class RoomTripStore @Inject constructor(private val dao: TripDao) : TripStore {
    override val trips: Flow<List<Trip>> = dao.all().map { list -> list.map { it.toTrip() } }

    override suspend fun create(name: String, places: List<Place>, bikeId: String, summary: TripSummary?, track: RoutedTrack?): Long {
        val now = System.currentTimeMillis()
        return dao.create(TripEntity(0, name, bikeId, now, now, summary?.toColumns(), UUID.randomUUID().toString()), places.toEntities(), track.encoded())
    }

    override suspend fun replace(id: Long, places: List<Place>, bikeId: String, summary: TripSummary?, track: RoutedTrack?) =
        dao.replace(id, bikeId, summary?.toColumns(), places.toEntities(), track.encoded(), System.currentTimeMillis())

    override suspend fun track(id: Long): RoutedTrack? = dao.track(id)?.let { withContext(Dispatchers.Default) { TrackCodec.decode(it) } }

    private suspend fun RoutedTrack?.encoded() = this?.let { withContext(Dispatchers.Default) { TrackCodec.encode(it) } }

    override suspend fun setSummary(id: Long, summary: TripSummary) =
        dao.setSummary(id, summary.variantId, summary.distanceM, summary.durationS, summary.ascentM)

    override suspend fun rename(id: Long, name: String) = dao.rename(id, name)

    override suspend fun delete(id: Long) = dao.delete(id)

    private fun TripWithWaypoints.toTrip() = Trip(
        id = trip.id,
        name = trip.name,
        places = waypoints.sortedBy { it.position }.map { Place(it.title, it.detail, LatLon(it.lat, it.lon)) },
        bikeId = trip.bikeId,
        summary = trip.summary?.run { TripSummary(variantId, distanceM, durationS, ascentM) },
        journeyId = trip.journeyId,
        journeyRank = trip.journeyRank,
        imported = trip.imported,
    )

    private fun TripSummary.toColumns() = SummaryColumns(variantId, distanceM, durationS, ascentM)

    private fun List<Place>.toEntities() =
        mapIndexed { i, p -> WaypointEntity(0, i, p.title, p.detail, p.position.lat, p.position.lon) }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class TripsModule {
    @Binds
    abstract fun bindTripStore(store: RoomTripStore): TripStore

    @Binds
    abstract fun bindJourneyStore(store: RoomJourneyStore): JourneyStore

    @Binds
    abstract fun bindCurrentTripStore(store: DataStoreCurrentTrip): CurrentTripStore
}
