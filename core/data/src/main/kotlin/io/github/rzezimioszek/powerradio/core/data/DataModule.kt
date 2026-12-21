package io.github.rzezimioszek.powerradio.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.rzezimioszek.powerradio.core.data.db.PowerRadioDatabase
import io.github.rzezimioszek.powerradio.core.data.db.StationDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal abstract class DataModule {
    @Binds
    abstract fun bindStationRepository(impl: DefaultStationRepository): StationRepository

    companion object {
        @Provides
        @Singleton
        fun database(@ApplicationContext context: Context): PowerRadioDatabase =
            Room.databaseBuilder(context, PowerRadioDatabase::class.java, "power_radio.db").build()

        @Provides
        fun stationDao(db: PowerRadioDatabase): StationDao = db.stationDao()

        @Provides
        @Singleton
        fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> =
            PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("data") }
    }
}
