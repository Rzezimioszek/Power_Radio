package io.github.rzezimioszek.powerradio.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/** Stan synchronizacji katalogów. */
@Singleton
class DataPreferences @Inject constructor(private val store: DataStore<Preferences>) {

    suspend fun curatedVersion(): Int = store.data.first()[CURATED_VERSION] ?: 0
    suspend fun curatedEtag(): String? = store.data.first()[CURATED_ETAG]
    suspend fun curatedCheckedAt(): Long = store.data.first()[CURATED_CHECKED_AT] ?: 0
    suspend fun discoverRefreshedAt(): Long = store.data.first()[DISCOVER_REFRESHED_AT] ?: 0

    suspend fun setCurated(version: Int, etag: String?, checkedAt: Long) = store.edit {
        it[CURATED_VERSION] = version
        if (etag != null) it[CURATED_ETAG] = etag
        it[CURATED_CHECKED_AT] = checkedAt
    }

    suspend fun setCuratedCheckedAt(checkedAt: Long) = store.edit { it[CURATED_CHECKED_AT] = checkedAt }

    suspend fun setDiscoverRefreshedAt(time: Long) = store.edit { it[DISCOVER_REFRESHED_AT] = time }

    private companion object {
        val CURATED_VERSION = intPreferencesKey("curated_version")
        val CURATED_ETAG = stringPreferencesKey("curated_etag")
        val CURATED_CHECKED_AT = longPreferencesKey("curated_checked_at")
        val DISCOVER_REFRESHED_AT = longPreferencesKey("discover_refreshed_at")
    }
}
