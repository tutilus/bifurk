package fr.bifurk.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction

/** Résultat d'un calcul. [key] résume tout ce dont il dépend ; [track] est compressé (`TrackCodec`). */
@Entity(tableName = "cached_route")
class CachedRouteEntity(
    @PrimaryKey val key: String,
    val track: ByteArray,
    @ColumnInfo("computed_at") val computedAt: Long,
    @ColumnInfo("used_at") val usedAt: Long,
)

@Dao
abstract class CachedRouteDao {
    @Query("SELECT * FROM cached_route WHERE `key` = :key")
    abstract suspend fun find(key: String): CachedRouteEntity?

    @Query("UPDATE cached_route SET used_at = :now WHERE `key` = :key")
    abstract suspend fun markUsed(key: String, now: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insert(route: CachedRouteEntity)

    @Query("DELETE FROM cached_route WHERE `key` NOT IN (SELECT `key` FROM cached_route ORDER BY used_at DESC LIMIT :max)")
    protected abstract suspend fun keepLatest(max: Int)

    /** Ajoute un résultat, puis ne garde que les [max] derniers utilisés. */
    @Transaction
    open suspend fun put(route: CachedRouteEntity, max: Int) {
        insert(route)
        keepLatest(max)
    }
}
