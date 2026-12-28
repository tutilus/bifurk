package fr.bifurk.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Voyage. @property uid identifiant unique au monde, pour une future synchronisation entre appareils. */
@Entity(tableName = "journey", indices = [Index("uid", unique = true)])
data class JourneyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val name: String,
    val archived: Boolean,
    @ColumnInfo("created_at") val createdAt: Long,
    @ColumnInfo("updated_at") val updatedAt: Long,
    val note: String = "",
    @ColumnInfo("km_per_day") val kmPerDay: Int? = null,
)

@Dao
abstract class JourneyDao {
    @Upsert
    protected abstract suspend fun upsert(trip: TripEntity): Long

    @Insert
    protected abstract suspend fun insert(waypoints: List<WaypointEntity>)

    @Query("DELETE FROM waypoint WHERE trip_id = :tripId")
    protected abstract suspend fun clearWaypoints(tripId: Long)

    @Query("SELECT * FROM trip WHERE id = :id")
    protected abstract suspend fun trip(id: Long): TripEntity?

    @Query("DELETE FROM trip WHERE id = :id")
    protected abstract suspend fun deleteTrip(id: Long)

    @Query("UPDATE journey SET km_per_day = :km WHERE id = :id")
    abstract suspend fun setKmPerDay(id: Long, km: Int)

    @Query("UPDATE trip SET arrival = :arrival WHERE id = :tripId")
    abstract suspend fun setArrival(tripId: Long, arrival: String)

    /**
     * Remplace toutes les étapes du voyage, dans l'ordre donné. Un trajet déjà connu garde son `uid`, sa date de création et
     * son éventuel tracé importé ; ceux qui ne sont plus dans la liste sont supprimés.
     */
    @Transaction
    open suspend fun replaceStages(journeyId: Long, stages: List<Pair<TripEntity, List<WaypointEntity>>>, now: Long) {
        val kept = stages.map { it.first.id }.toSet()
        tripIds(journeyId).filter { it !in kept }.forEach { deleteTrip(it) }
        stages.forEachIndexed { rank, (stage, waypoints) ->
            val old = if (stage.id == 0L) null else trip(stage.id)
            val row = stage.copy(
                journeyId = journeyId,
                journeyRank = rank,
                uid = old?.uid ?: stage.uid,
                createdAt = old?.createdAt ?: stage.createdAt,
                imported = old?.imported ?: false,
            )
            val created = upsert(row)
            val id = if (stage.id == 0L) created else stage.id
            clearWaypoints(id)
            insert(waypoints.map { it.copy(tripId = id) })
        }
        touch(journeyId, now)
    }

    /** Voyage et ses étapes, ensemble. @return l'identifiant du voyage. */
    @Transaction
    open suspend fun create(journey: JourneyEntity, stages: List<Pair<TripEntity, List<WaypointEntity>>>, now: Long): Long {
        val id = insert(journey)
        replaceStages(id, stages, now)
        return id
    }

    /** Le plus récemment créé d'abord. */
    @Query("SELECT * FROM journey ORDER BY created_at DESC, id DESC")
    abstract fun all(): Flow<List<JourneyEntity>>

    @Insert
    abstract suspend fun insert(journey: JourneyEntity): Long

    @Query("UPDATE journey SET name = :name, updated_at = :now WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String, now: Long)

    @Query("UPDATE journey SET note = :note, updated_at = :now WHERE id = :id")
    abstract suspend fun setNote(id: Long, note: String, now: Long)

    @Query("UPDATE journey SET archived = :archived, updated_at = :now WHERE id = :id")
    abstract suspend fun setArchived(id: Long, archived: Boolean, now: Long)

    @Query("UPDATE journey SET updated_at = :now WHERE id = :id")
    protected abstract suspend fun touch(id: Long, now: Long)

    @Query("SELECT id FROM trip WHERE journey_id = :id ORDER BY journey_rank, id")
    protected abstract suspend fun tripIds(id: Long): List<Long>

    @Query("SELECT journey_id FROM trip WHERE id = :tripId")
    protected abstract suspend fun journeyOf(tripId: Long): Long?

    @Query("UPDATE trip SET journey_id = :journeyId, journey_rank = :rank, pinned = 1 WHERE id = :tripId")
    protected abstract suspend fun place(tripId: Long, journeyId: Long?, rank: Int)

    @Query("DELETE FROM trip WHERE journey_id = :id")
    protected abstract suspend fun deleteTrips(id: Long)

    @Query("DELETE FROM journey WHERE id = :id")
    protected abstract suspend fun deleteOnly(id: Long)

    /** Met le trajet à la fin du voyage, ou hors de tout voyage si [journeyId] est `null`. */
    @Transaction
    open suspend fun assign(tripId: Long, journeyId: Long?, now: Long) {
        val previous = journeyOf(tripId)
        if (previous == journeyId) return
        val others = journeyId?.let { tripIds(it) }.orEmpty()
        others.forEachIndexed { rank, id -> place(id, journeyId, rank) }
        place(tripId, journeyId, others.size)
        listOfNotNull(previous, journeyId).forEach { touch(it, now) }
    }

    /** Avance ou recule le trajet de [offset] places dans son voyage ; sans effet au-delà des extrémités. */
    @Transaction
    open suspend fun move(tripId: Long, offset: Int, now: Long) {
        val journeyId = journeyOf(tripId) ?: return
        val ids = tripIds(journeyId).toMutableList()
        val from = ids.indexOf(tripId)
        val to = (from + offset).coerceIn(ids.indices)
        if (to == from) return
        ids.add(to, ids.removeAt(from))
        ids.forEachIndexed { rank, id -> place(id, journeyId, rank) }
        touch(journeyId, now)
    }

    /** @param withTrips supprime aussi ses trajets ; sinon, ils restent, hors de tout voyage. */
    @Transaction
    open suspend fun delete(id: Long, withTrips: Boolean) {
        if (withTrips) deleteTrips(id)
        deleteOnly(id)
    }
}
