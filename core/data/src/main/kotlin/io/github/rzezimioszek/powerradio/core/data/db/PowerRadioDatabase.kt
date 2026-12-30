package io.github.rzezimioszek.powerradio.core.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [StationEntity::class, FavoriteEntity::class, RecentEntity::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)], // 2: stations.country
    exportSchema = true,
)
abstract class PowerRadioDatabase : RoomDatabase() {
    abstract fun stationDao(): StationDao
}
