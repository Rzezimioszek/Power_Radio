package io.github.rzezimioszek.powerradio.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import io.github.rzezimioszek.powerradio.core.model.Countries
import io.github.rzezimioszek.powerradio.core.model.EqualizerCurve
import io.github.rzezimioszek.powerradio.core.model.EqualizerPreset
import io.github.rzezimioszek.powerradio.core.model.EqualizerState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Stan synchronizacji katalogów i ustawienia, z których korzysta też serwis odtwarzania. */
@Singleton
class DataPreferences @Inject constructor(private val store: DataStore<Preferences>) {

    /** Kraje katalogu „Odkrywaj”; Polska zawsze pierwsza. */
    val countries: Flow<List<String>> = store.data
        .map { Countries.normalize(it[COUNTRIES].orEmpty()) }
        .distinctUntilChanged()

    suspend fun setCountries(codes: Collection<String>) = store.edit { it[COUNTRIES] = codes.toSet() }

    /** Czy szukać okładek granych utworów (wysyła wykonawcę i tytuł do katalogu Apple). */
    val coversEnabled: Flow<Boolean> = store.data.map { it[COVERS_ENABLED] ?: true }.distinctUntilChanged()

    suspend fun setCoversEnabled(enabled: Boolean) = store.edit { it[COVERS_ENABLED] = enabled }

    /** Adresy urządzeń Bluetooth, po których połączeniu radio samo zaczyna grać. */
    val autoStartDevices: Flow<Set<String>> = store.data.map { it[AUTO_START_DEVICES].orEmpty() }.distinctUntilChanged()

    suspend fun setAutoStartDevices(addresses: Set<String>) = store.edit { it[AUTO_START_DEVICES] = addresses }

    /** Korektor dla stacji: jej własna krzywa, a gdy jej nie ma — wspólna. */
    fun equalizer(stationId: String?): Flow<EqualizerState> = store.data.map { prefs ->
        EqualizerState(
            enabled = prefs[EQUALIZER_ENABLED] ?: false,
            shared = EqualizerCurve.decode(prefs[EQUALIZER]) ?: EqualizerPreset.Flat.curve,
            own = stationId?.let { EqualizerCurve.decode(prefs[equalizerKey(it)]) },
            custom = EqualizerCurve.decode(prefs[EQUALIZER_CUSTOM]),
        )
    }.distinctUntilChanged()

    suspend fun setEqualizer(stationId: String?, state: EqualizerState) = store.edit { prefs ->
        prefs[EQUALIZER_ENABLED] = state.enabled
        prefs[EQUALIZER] = state.shared.encode()
        if (stationId != null) {
            val own = state.own
            if (own != null) prefs[equalizerKey(stationId)] = own.encode() else prefs.remove(equalizerKey(stationId))
        }
        state.custom?.let { prefs[EQUALIZER_CUSTOM] = it.encode() }
    }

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
        val COVERS_ENABLED = booleanPreferencesKey("covers_enabled")
        val AUTO_START_DEVICES = stringSetPreferencesKey("auto_start_devices")
        val EQUALIZER_ENABLED = booleanPreferencesKey("equalizer_enabled")
        val EQUALIZER = stringPreferencesKey("equalizer")
        val EQUALIZER_CUSTOM = stringPreferencesKey("equalizer_custom")
        val COUNTRIES = stringSetPreferencesKey("discover_countries")

        fun equalizerKey(stationId: String) = stringPreferencesKey("equalizer_station_$stationId")

        /** Polska ma klucz bez kodu — taki był w wersji 1.0, z samymi polskimi stacjami. */
        fun refreshedAtKey(country: String) =
            longPreferencesKey(if (country == Countries.POLAND) "discover_refreshed_at" else "discover_refreshed_at_$country")
    }
}
