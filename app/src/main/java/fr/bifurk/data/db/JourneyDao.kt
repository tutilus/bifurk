package fr.bifurk.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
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
)

@Dao
abstract class JourneyDao {
    /** Le plus récemment créé d'abord. */
    @Query("SELECT * FROM journey ORDER BY created_at DESC, id DESC")
    abstract fun all(): Flow<List<JourneyEntity>>

    @Insert
    abstract suspend fun insert(journey: JourneyEntity): Long

    @Query("UPDATE journey SET name = :name, updated_at = :now WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String, now: Long)

    @Query("UPDATE journey SET archived = :archived, updated_at = :now WHERE id = :id")
    abstract suspend fun setArchived(id: Long, archived: Boolean, now: Long)

    @Query("UPDATE journey SET updated_at = :now WHERE id = :id")
    protected abstract suspend fun touch(id: Long, now: Long)

    @Query("SELECT id FROM trip WHERE journey_id = :id ORDER BY journey_rank, id")
    protected abstract suspend fun tripIds(id: Long): List<Long>

    @Query("SELECT journey_id FROM trip WHERE id = :tripId")
    protected abstract suspend fun journeyOf(tripId: Long): Long?

    @Query("UPDATE trip SET journey_id = :journeyId, journey_rank = :rank WHERE id = :tripId")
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
