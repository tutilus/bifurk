package fr.bifurk.data.trips

import fr.bifurk.data.db.JourneyDao
import fr.bifurk.data.db.JourneyEntity
import fr.bifurk.data.db.TripEntity
import fr.bifurk.model.Journey
import fr.bifurk.model.StopKind
import fr.bifurk.model.Trip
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
    suspend fun setNote(id: Long, note: String)
    suspend fun setArchived(id: Long, archived: Boolean)

    /** Crée un voyage avec ses étapes. @return son identifiant. */
    suspend fun create(name: String, stages: List<Trip>, kmPerDay: Int?): Long

    /**
     * Remplace toutes les étapes du voyage, dans l'ordre donné. Celles d'identifiant 0 sont créées ; celles qui manquent sont
     * supprimées.
     *
     * @param kmPerDay `null` : inchangé.
     */
    suspend fun replaceStages(id: Long, stages: List<Trip>, kmPerDay: Int? = null)
    suspend fun setArrival(tripId: Long, arrival: StopKind)

    /** Remplace le nom, les points et les chiffres d'une seule étape. */
    suspend fun replaceStage(stage: Trip)

    /** @param withTrips supprime aussi ses trajets ; sinon, ils restent, hors de tout voyage. */
    suspend fun delete(id: Long, withTrips: Boolean)

    /** Met un trajet à la fin d'un voyage, en le retirant du précédent ; `null` : hors de tout voyage. */
    suspend fun assign(tripId: Long, journeyId: Long?)

    /** Avance (négatif) ou recule un trajet dans son voyage. */
    suspend fun move(tripId: Long, offset: Int)
}

class RoomJourneyStore @Inject constructor(private val dao: JourneyDao, private val trips: TripStore) : JourneyStore {
    override val journeys: Flow<List<Journey>> = combine(dao.all(), trips.trips) { journeys, all ->
        val byJourney = all.groupBy { it.journeyId }
        journeys.map { j ->
            Journey(j.id, j.name, j.archived, byJourney[j.id].orEmpty().sortedWith(compareBy({ it.journeyRank }, { it.id })), j.note, j.kmPerDay)
        }
    }

    override suspend fun create(name: String): Long {
        val now = System.currentTimeMillis()
        return dao.insert(JourneyEntity(0, UUID.randomUUID().toString(), name, archived = false, now, now))
    }

    override suspend fun create(name: String, stages: List<Trip>, kmPerDay: Int?): Long {
        val now = System.currentTimeMillis()
        val journey = JourneyEntity(0, UUID.randomUUID().toString(), name, archived = false, now, now, kmPerDay = kmPerDay)
        return dao.create(journey, stages.map { it.toRow(now) }, now)
    }

    override suspend fun replaceStages(id: Long, stages: List<Trip>, kmPerDay: Int?) {
        val now = System.currentTimeMillis()
        dao.replaceStages(id, stages.map { it.toRow(now) }, now)
        if (kmPerDay != null) dao.setKmPerDay(id, kmPerDay)
    }

    override suspend fun setArrival(tripId: Long, arrival: StopKind) = dao.setArrival(tripId, arrival.name)

    override suspend fun replaceStage(stage: Trip) {
        trips.replace(stage.id, stage.places, stage.bikeId, stage.summary)
        trips.rename(stage.id, stage.name)
    }

    private fun Trip.toRow(now: Long) = TripEntity(
        id = id,
        name = name,
        bikeId = bikeId,
        createdAt = now,
        updatedAt = now,
        summary = summary?.toColumns(),
        uid = UUID.randomUUID().toString(),
        note = note,
        arrival = arrival.name,
    ) to places.toEntities()

    override suspend fun rename(id: Long, name: String) = dao.rename(id, name, System.currentTimeMillis())
    override suspend fun setNote(id: Long, note: String) = dao.setNote(id, note, System.currentTimeMillis())
    override suspend fun setArchived(id: Long, archived: Boolean) = dao.setArchived(id, archived, System.currentTimeMillis())
    override suspend fun delete(id: Long, withTrips: Boolean) = dao.delete(id, withTrips)
    override suspend fun assign(tripId: Long, journeyId: Long?) = dao.assign(tripId, journeyId, System.currentTimeMillis())
    override suspend fun move(tripId: Long, offset: Int) = dao.move(tripId, offset, System.currentTimeMillis())
}
