package io.github.rzezimioszek.powerradio.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [StationEntity::class, FavoriteEntity::class, RecentEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class PowerRadioDatabase : RoomDatabase() {
    abstract fun stationDao(): StationDao
}
