package fr.bifurk.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** @property uid identifiant unique au monde, pour une future synchronisation entre appareils. */
@Entity(
    tableName = "trip",
    foreignKeys = [ForeignKey(JourneyEntity::class, ["id"], ["journey_id"], onDelete = ForeignKey.SET_NULL)],
    indices = [Index("uid", unique = true), Index("journey_id")],
)
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo("bike_id") val bikeId: String,
    @ColumnInfo("created_at") val createdAt: Long,
    @ColumnInfo("updated_at") val updatedAt: Long,
    @Embedded val summary: SummaryColumns?,
    val uid: String,
    @ColumnInfo("journey_id") val journeyId: Long? = null,
    @ColumnInfo("journey_rank") val journeyRank: Int = 0,
    /** Son tracé vient d'un fichier : voir [TripTrackEntity]. */
    val imported: Boolean = false,
    val note: String = "",
    /** Nom d'un `StopKind`. */
    val arrival: String = "FIXED",
    /** Faux : trajet de l'historique. */
    val pinned: Boolean = true,
)

/** Chiffres de la variante choisie, tous absents tant qu'aucun calcul n'a abouti. */
data class SummaryColumns(
    @ColumnInfo("variant_id") val variantId: String,
    @ColumnInfo("distance_m") val distanceM: Int,
    @ColumnInfo("duration_s") val durationS: Int,
    @ColumnInfo("ascent_m") val ascentM: Int?,
)

/** @property position rang dans le trajet : 0 pour le départ, le plus grand pour l'arrivée. */
@Entity(
    tableName = "waypoint",
    primaryKeys = ["trip_id", "position"],
    foreignKeys = [ForeignKey(TripEntity::class, ["id"], ["trip_id"], onDelete = ForeignKey.CASCADE)],
)
data class WaypointEntity(
    @ColumnInfo("trip_id") val tripId: Long,
    val position: Int,
    val title: String,
    val detail: String,
    val lat: Double,
    val lon: Double,
    /** Nom d'un `Stay`. */
    val stay: String? = null,
)

/** Tracé importé, compressé (`TrackCodec`). Table à part : la liste des trajets n'a pas à le lire. */
@Entity(
    tableName = "trip_track",
    foreignKeys = [ForeignKey(TripEntity::class, ["id"], ["trip_id"], onDelete = ForeignKey.CASCADE)],
)
class TripTrackEntity(@PrimaryKey @ColumnInfo("trip_id") val tripId: Long, val track: ByteArray)

data class TripWithWaypoints(
    @Embedded val trip: TripEntity,
    /** Dans un ordre quelconque : à trier par [WaypointEntity.position]. */
    @Relation(parentColumn = "id", entityColumn = "trip_id") val waypoints: List<WaypointEntity>,
)

@Dao
abstract class TripDao {
    /** Le plus récemment enregistré d'abord. */
    @Transaction
    @Query("SELECT * FROM trip ORDER BY updated_at DESC, id DESC")
    abstract fun all(): Flow<List<TripWithWaypoints>>

    @Insert
    protected abstract suspend fun insert(trip: TripEntity): Long

    @Insert
    protected abstract suspend fun insert(waypoints: List<WaypointEntity>)

    @Query("UPDATE trip SET bike_id = :bikeId, imported = :imported, updated_at = :now WHERE id = :id")
    protected abstract suspend fun touch(id: Long, bikeId: String, imported: Boolean, now: Long): Int

    @Insert
    protected abstract suspend fun insert(track: TripTrackEntity)

    @Query("DELETE FROM trip_track WHERE trip_id = :id")
    protected abstract suspend fun clearTrack(id: Long)

    @Query("SELECT track FROM trip_track WHERE trip_id = :id")
    abstract suspend fun track(id: Long): ByteArray?

    @Query("DELETE FROM waypoint WHERE trip_id = :id")
    protected abstract suspend fun clearWaypoints(id: Long)

    @Query(
        "UPDATE trip SET variant_id = :variantId, distance_m = :distanceM, duration_s = :durationS, ascent_m = :ascentM " +
            "WHERE id = :id",
    )
    abstract suspend fun setSummary(id: Long, variantId: String?, distanceM: Int?, durationS: Int?, ascentM: Int?)

    @Query("UPDATE trip SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String)

    @Query("UPDATE trip SET note = :note WHERE id = :id")
    abstract suspend fun setNote(id: Long, note: String)

    @Query("UPDATE trip SET pinned = :pinned WHERE id = :id")
    abstract suspend fun setPinned(id: Long, pinned: Boolean)

    @Query("UPDATE trip SET updated_at = :now WHERE id = :id")
    abstract suspend fun setUpdated(id: Long, now: Long)

    /** Retire de l'historique tout ce qui dépasse les [keep] trajets les plus récents. */
    @Query(
        "DELETE FROM trip WHERE pinned = 0 AND journey_id IS NULL AND id NOT IN " +
            "(SELECT id FROM trip WHERE pinned = 0 AND journey_id IS NULL ORDER BY updated_at DESC, id DESC LIMIT :keep)",
    )
    abstract suspend fun trimHistory(keep: Int)

    @Query("DELETE FROM trip WHERE id = :id")
    abstract suspend fun delete(id: Long)

    /**
     * @param waypoints leur [WaypointEntity.tripId] est remplacé par l'identifiant créé, renvoyé ;
     * @param track tracé importé, s'il y en a un.
     */
    @Transaction
    open suspend fun create(trip: TripEntity, waypoints: List<WaypointEntity>, track: ByteArray?): Long {
        val id = insert(trip.copy(imported = track != null))
        insert(waypoints.map { it.copy(tripId = id) })
        if (track != null) insert(TripTrackEntity(id, track))
        return id
    }

    /** Remplace les points, le vélo, les chiffres et le tracé importé d'un trajet ; sans effet s'il a été supprimé. */
    @Transaction
    open suspend fun replace(
        id: Long,
        bikeId: String,
        summary: SummaryColumns?,
        waypoints: List<WaypointEntity>,
        track: ByteArray?,
        now: Long,
    ) {
        if (touch(id, bikeId, track != null, now) == 0) return
        clearTrack(id)
        if (track != null) insert(TripTrackEntity(id, track))
        clearWaypoints(id)
        insert(waypoints.map { it.copy(tripId = id) })
        setSummary(id, summary?.variantId, summary?.distanceM, summary?.durationS, summary?.ascentM)
    }
}
