package fr.bifurk.data.trips

import fr.bifurk.data.db.JourneyDao
import fr.bifurk.data.db.JourneyEntity
import fr.bifurk.model.Journey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.util.UUID
import javax.inject.Inject

/** Voyages de l'utilisateur, sur ce téléphone seulement. */
interface JourneyStore {
    /** Le plus récemment créé d'abord, trajets dans l'ordre du voyage. */
    val journeys: Flow<List<Journey>>

    /** @return l'identifiant du nouveau voyage. */
    suspend fun create(name: String): Long
    suspend fun rename(id: Long, name: String)
    suspend fun setArchived(id: Long, archived: Boolean)

    /** @param withTrips supprime aussi ses trajets ; sinon, ils restent, hors de tout voyage. */
    suspend fun delete(id: Long, withTrips: Boolean)

    /** Met un trajet à la fin d'un voyage, en le retirant du précédent ; `null` : hors de tout voyage. */
    suspend fun assign(tripId: Long, journeyId: Long?)

    /** Avance (négatif) ou recule un trajet dans son voyage. */
    suspend fun move(tripId: Long, offset: Int)
}

class RoomJourneyStore @Inject constructor(private val dao: JourneyDao, trips: TripStore) : JourneyStore {
    override val journeys: Flow<List<Journey>> = combine(dao.all(), trips.trips) { journeys, all ->
        val byJourney = all.groupBy { it.journeyId }
        journeys.map { j -> Journey(j.id, j.name, j.archived, byJourney[j.id].orEmpty().sortedWith(compareBy({ it.journeyRank }, { it.id }))) }
    }

    override suspend fun create(name: String): Long {
        val now = System.currentTimeMillis()
        return dao.insert(JourneyEntity(0, UUID.randomUUID().toString(), name, archived = false, now, now))
    }

    override suspend fun rename(id: Long, name: String) = dao.rename(id, name, System.currentTimeMillis())
    override suspend fun setArchived(id: Long, archived: Boolean) = dao.setArchived(id, archived, System.currentTimeMillis())
    override suspend fun delete(id: Long, withTrips: Boolean) = dao.delete(id, withTrips)
    override suspend fun assign(tripId: Long, journeyId: Long?) = dao.assign(tripId, journeyId, System.currentTimeMillis())
    override suspend fun move(tripId: Long, offset: Int) = dao.move(tripId, offset, System.currentTimeMillis())
}
