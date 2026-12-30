package io.github.rzezimioszek.powerradio.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import io.github.rzezimioszek.powerradio.core.model.Countries
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Stan synchronizacji katalogów i kraje wybrane w „Odkrywaj”. */
@Singleton
class DataPreferences @Inject constructor(private val store: DataStore<Preferences>) {

    /** Kraje katalogu „Odkrywaj”; Polska zawsze pierwsza. */
    val countries: Flow<List<String>> = store.data
        .map { Countries.normalize(it[COUNTRIES].orEmpty()) }
        .distinctUntilChanged()

    suspend fun setCountries(codes: Collection<String>) = store.edit { it[COUNTRIES] = codes.toSet() }

    suspend fun curatedVersion(): Int = store.data.first()[CURATED_VERSION] ?: 0
    suspend fun curatedEtag(): String? = store.data.first()[CURATED_ETAG]
    suspend fun curatedCheckedAt(): Long = store.data.first()[CURATED_CHECKED_AT] ?: 0
    suspend fun discoverRefreshedAt(country: String): Long = store.data.first()[refreshedAtKey(country)] ?: 0

    suspend fun setCurated(version: Int, etag: String?, checkedAt: Long) = store.edit {
        it[CURATED_VERSION] = version
        if (etag != null) it[CURATED_ETAG] = etag
        it[CURATED_CHECKED_AT] = checkedAt
    }

    suspend fun setCuratedCheckedAt(checkedAt: Long) = store.edit { it[CURATED_CHECKED_AT] = checkedAt }

    suspend fun setDiscoverRefreshedAt(country: String, time: Long) = store.edit { it[refreshedAtKey(country)] = time }

    private companion object {
        val CURATED_VERSION = intPreferencesKey("curated_version")
        val CURATED_ETAG = stringPreferencesKey("curated_etag")
        val CURATED_CHECKED_AT = longPreferencesKey("curated_checked_at")
        val COUNTRIES = stringSetPreferencesKey("discover_countries")

        /** Polska ma klucz bez kodu — taki był w wersji 1.0, z samymi polskimi stacjami. */
        fun refreshedAtKey(country: String) =
            longPreferencesKey(if (country == Countries.POLAND) "discover_refreshed_at" else "discover_refreshed_at_$country")
    }
}
