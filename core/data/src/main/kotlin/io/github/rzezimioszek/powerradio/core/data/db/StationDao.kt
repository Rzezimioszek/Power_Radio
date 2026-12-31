package io.github.rzezimioszek.powerradio.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import io.github.rzezimioszek.powerradio.core.model.StationSource
import kotlinx.coroutines.flow.Flow

@Dao
interface StationDao {

    /** Tylko stacje obecne w aktualnym katalogu (position >= 0) — zob. [replaceSource]. */
    @Query("SELECT * FROM stations WHERE source = :source AND position >= 0 ORDER BY position")
    fun observeBySource(source: StationSource): Flow<List<StationEntity>>

    @Query("SELECT s.* FROM stations s JOIN favorites f ON f.stationId = s.id ORDER BY f.addedAt")
    fun observeFavorites(): Flow<List<StationEntity>>

    @Query("SELECT stationId FROM favorites")
    fun observeFavoriteIds(): Flow<List<String>>

    @Query("SELECT s.* FROM stations s JOIN recents r ON r.stationId = s.id ORDER BY r.playedAt DESC LIMIT :limit")
    fun observeRecents(limit: Int): Flow<List<StationEntity>>

    /** Kuratorowane przed Radio Browser (enum zapisany nazwą: „Curated” < „RadioBrowser”), potem wg pozycji. */
    @Query(
        """
        SELECT * FROM stations
        WHERE searchKey LIKE '%' || :key || '%'
        ORDER BY source, position < 0, position
        LIMIT :limit
        """,
    )
    fun search(key: String, limit: Int): Flow<List<StationEntity>>

    @Query("SELECT * FROM stations WHERE id = :id")
    suspend fun get(id: String): StationEntity?

    @Query("SELECT COUNT(*) FROM stations WHERE source = :source")
    suspend fun count(source: StationSource): Int

    /** Liczba stacji kraju w aktualnym katalogu; [country] null = Polska. */
    @Query("SELECT COUNT(*) FROM stations WHERE source = :source AND country IS :country AND position >= 0")
    suspend fun countInCountry(source: StationSource, country: String?): Int

    /** Kraje obecne w aktualnym katalogu (bez Polski, która ma null). */
    @Query("SELECT DISTINCT country FROM stations WHERE source = :source AND country IS NOT NULL AND position >= 0")
    suspend fun foreignCountries(source: StationSource): List<String>

    @Query("SELECT * FROM stations WHERE source = :source AND position >= 0 ORDER BY position")
    suspend fun getBySource(source: StationSource): List<StationEntity>

    @Query("SELECT s.* FROM stations s JOIN recents r ON r.stationId = s.id ORDER BY r.playedAt DESC LIMIT 1")
    suspend fun lastPlayed(): StationEntity?

    /**
     * Podmienia katalog jednego źródła. Stacje z ulubionych i historii zostają, nawet jeśli
     * wypadły z katalogu (np. spadły w rankingu Radio Browser) — inaczej zniknęłyby z ulubionych.
     * Dostają position = -1, więc nie pokazują się już na liście źródła.
     */
    @Transaction
    suspend fun replaceSource(source: StationSource, stations: List<StationEntity>) {
        deleteUnreferenced(source)
        detach(source)
        upsert(stations)
    }

    /** Jak [replaceSource], ale tylko w obrębie jednego kraju; pusta lista usuwa kraj z katalogu. */
    @Transaction
    suspend fun replaceCountry(source: StationSource, country: String?, stations: List<StationEntity>) {
        deleteUnreferencedInCountry(source, country)
        detachCountry(source, country)
        upsert(stations)
    }

    @Query("UPDATE stations SET position = -1 WHERE source = :source AND country IS :country")
    suspend fun detachCountry(source: StationSource, country: String?)

    @Query(
        """
        DELETE FROM stations WHERE source = :source AND country IS :country
        AND id NOT IN (SELECT stationId FROM favorites)
        AND id NOT IN (SELECT stationId FROM recents)
        """,
    )
    suspend fun deleteUnreferencedInCountry(source: StationSource, country: String?)

    @Query("UPDATE stations SET position = -1 WHERE source = :source")
    suspend fun detach(source: StationSource)

    @Query(
        """
        DELETE FROM stations WHERE source = :source
        AND id NOT IN (SELECT stationId FROM favorites)
        AND id NOT IN (SELECT stationId FROM recents)
        """,
    )
    suspend fun deleteUnreferenced(source: StationSource)

    @Upsert
    suspend fun upsert(stations: List<StationEntity>)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE stationId = :id)")
    suspend fun isFavorite(id: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(favorite: FavoriteEntity)

    /** Zapisuje kolejność ulubionych; dodane w międzyczasie (spoza [ids]) zostają na końcu. */
    @Transaction
    suspend fun reorderFavorites(ids: List<String>) = ids.forEachIndexed { index, id -> setFavoritePosition(id, index + 1L) }

    @Query("UPDATE favorites SET addedAt = :position WHERE stationId = :id")
    suspend fun setFavoritePosition(id: String, position: Long)

    @Query("DELETE FROM favorites WHERE stationId = :id")
    suspend fun removeFavorite(id: String)

    @Transaction
    suspend fun addRecent(recent: RecentEntity, keep: Int) {
        insertRecent(recent)
        trimRecents(keep)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecent(recent: RecentEntity)

    @Query("DELETE FROM recents WHERE stationId NOT IN (SELECT stationId FROM recents ORDER BY playedAt DESC LIMIT :keep)")
    suspend fun trimRecents(keep: Int)
}
