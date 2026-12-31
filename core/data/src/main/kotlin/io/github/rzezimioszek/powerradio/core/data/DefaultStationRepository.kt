package io.github.rzezimioszek.powerradio.core.data

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.rzezimioszek.powerradio.core.data.db.FavoriteEntity
import io.github.rzezimioszek.powerradio.core.data.db.RecentEntity
import io.github.rzezimioszek.powerradio.core.data.db.StationDao
import io.github.rzezimioszek.powerradio.core.data.db.StationEntity
import io.github.rzezimioszek.powerradio.core.data.db.toEntity
import io.github.rzezimioszek.powerradio.core.data.db.toStation
import io.github.rzezimioszek.powerradio.core.data.remote.HttpJson
import io.github.rzezimioszek.powerradio.core.data.remote.RadioBrowserClient
import io.github.rzezimioszek.powerradio.core.model.Countries
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.StationCatalog
import io.github.rzezimioszek.powerradio.core.model.StationSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DefaultStationRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: StationDao,
    private val prefs: DataPreferences,
    private val http: HttpJson,
    private val radioBrowser: RadioBrowserClient,
) : StationRepository {

    private val seedMutex = Mutex()
    private val refreshMutex = Mutex()

    @Volatile private var seeded = false

    /** Zadania „wyślij i zapomnij” (licznik kliknięć), niezależne od ekranu, który je zlecił. */
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val curated: Flow<List<Station>> = observe { dao.observeBySource(StationSource.Curated) }
    override val discover: Flow<List<Station>> = observe { dao.observeBySource(StationSource.RadioBrowser) }
    override val countries: Flow<List<String>> = prefs.countries
    override val favorites: Flow<List<Station>> = observe { dao.observeFavorites() }
    override val recents: Flow<List<Station>> = observe { dao.observeRecents(RECENTS_SHOWN) }
    override val favoriteIds: Flow<Set<String>> = dao.observeFavoriteIds().map { it.toSet() }

    override fun search(query: String): Flow<List<Station>> {
        val key = StationText.searchKey(query)
        if (key.isEmpty()) return flowOf(emptyList())
        return observe { dao.search(key, SEARCH_LIMIT) }
    }

    override suspend fun setCountries(codes: Collection<String>) {
        prefs.setCountries(codes)
    }

    override suspend fun station(id: String): Station? {
        ensureSeeded()
        return dao.get(id)?.toStation()
    }

    override suspend fun remember(stations: List<Station>) {
        ensureSeeded()
        val missing = stations.distinctBy { it.id }.mapNotNull { station ->
            val streams = station.streams.filter { it.url.isWebAddress() }
            if (streams.isEmpty() || dao.get(station.id) != null) return@mapNotNull null
            station.copy(streams = streams, logo = station.logo?.takeIf { it.isWebAddress() })
        }
        // Pozycja -1 = poza katalogiem, tak jak stacje, które z niego wypadły.
        if (missing.isNotEmpty()) dao.upsert(missing.map { it.toEntity(position = -1) })
    }

    private fun String.isWebAddress() = startsWith("https://", ignoreCase = true) || startsWith("http://", ignoreCase = true)

    override suspend fun toggleFavorite(id: String) {
        if (dao.isFavorite(id)) dao.removeFavorite(id) else dao.addFavorite(FavoriteEntity(id, System.currentTimeMillis()))
    }

    override suspend fun reorderFavorites(ids: List<String>) = dao.reorderFavorites(ids)

    override suspend fun onPlayed(id: String) {
        dao.addRecent(RecentEntity(id, System.currentTimeMillis()), keep = RECENTS_KEPT)
        if (id.startsWith(StationCatalogParser.RADIO_BROWSER_PREFIX)) {
            backgroundScope.launch {
                runCatching { radioBrowser.countClick(id.removePrefix(StationCatalogParser.RADIO_BROWSER_PREFIX)) }
            }
        }
    }

    override suspend fun lastPlayed(): Station? {
        ensureSeeded()
        return dao.lastPlayed()?.toStation()
    }

    override suspend fun refresh(force: Boolean): RefreshResult = refreshMutex.withLock {
        ensureSeeded()
        val now = System.currentTimeMillis()
        val errors = mutableListOf<String>()

        val curatedUpdated = attempt(errors, "lista stacji") {
            if (BuildConfig.STATIONS_URL.isNotEmpty() && (force || now - prefs.curatedCheckedAt() > CURATED_TTL_MS)) {
                refreshCurated(BuildConfig.STATIONS_URL, now)
            } else {
                false
            }
        } ?: false

        val discoverCount = attempt(errors, "Radio Browser") {
            refreshDiscover(now, force)
        }

        RefreshResult(curatedUpdated, discoverCount, errors)
    }

    private suspend fun refreshCurated(url: String, now: Long): Boolean {
        val response = http.get(url, prefs.curatedEtag())
        val body = response.body
        if (body == null) { // 304 Not Modified
            prefs.setCuratedCheckedAt(now)
            return false
        }
        val catalog = StationCatalogParser.parse(body)
        val current = prefs.curatedVersion()
        val newer = catalog.version > current
        if (newer) importCurated(catalog)
        prefs.setCurated(maxOf(current, catalog.version), response.etag, now)
        return newer
    }

    /**
     * Odświeża nieaktualne kraje i usuwa odznaczone. Awaria jednego kraju nie blokuje pozostałych.
     * Zwraca liczbę pobranych stacji albo null, gdy nic nie wymagało odświeżenia.
     */
    private suspend fun refreshDiscover(now: Long, force: Boolean): Int? {
        val selected = prefs.countries.first()
        (dao.foreignCountries(StationSource.RadioBrowser) - selected.toSet())
            .forEach { dao.replaceCountry(StationSource.RadioBrowser, it, emptyList()) }

        var total: Int? = null
        var failure: IOException? = null
        for (country in selected) {
            val stale = now - prefs.discoverRefreshedAt(country) > DISCOVER_TTL_MS
            if (!force && !stale && dao.countInCountry(StationSource.RadioBrowser, country.dbCode()) > 0) continue
            try {
                total = (total ?: 0) + refreshCountry(country, now)
            } catch (e: IOException) {
                Log.w(TAG, "Katalog kraju $country", e)
                failure = e
            }
        }
        failure?.let { throw it }
        return total
    }

    private suspend fun refreshCountry(country: String, now: Long): Int {
        val discovered = radioBrowser.stations(country)
        if (discovered.isEmpty()) return 0 // nie czyścimy katalogu przy pustej odpowiedzi
        val curated = if (country == Countries.POLAND) dao.getBySource(StationSource.Curated).map { it.toStation() } else emptyList()
        val unique = StationMerger.discoverWithoutDuplicates(curated, discovered)
        val offset = Countries.all.indexOf(country) * POSITIONS_PER_COUNTRY
        dao.replaceCountry(
            StationSource.RadioBrowser,
            country.dbCode(),
            unique.mapIndexed { index, station -> station.toEntity(offset + index) },
        )
        prefs.setDiscoverRefreshedAt(country, now)
        return unique.size
    }

    /** W bazie polskie stacje mają kraj null (tak jak zapisane przez wersję 1.0). */
    private fun String.dbCode(): String? = takeIf { it != Countries.POLAND }

    /** Wbudowana lista trafia do bazy przy pierwszym starcie i gdy aktualizacja aplikacji przynosi nowszą. */
    private suspend fun ensureSeeded() {
        if (seeded) return
        seedMutex.withLock {
            if (seeded) return
            val bundled = withContext(Dispatchers.IO) {
                context.assets.open(BUNDLED_ASSET).bufferedReader().use { StationCatalogParser.parse(it.readText()) }
            }
            if (bundled.version > prefs.curatedVersion() || dao.count(StationSource.Curated) == 0) {
                importCurated(bundled)
                prefs.setCurated(bundled.version, etag = null, checkedAt = 0)
            }
            seeded = true
        }
    }

    private suspend fun importCurated(catalog: StationCatalog) {
        val entities = catalog.stations.mapIndexed { index, station ->
            station.copy(source = StationSource.Curated).toEntity(index)
        }
        dao.replaceSource(StationSource.Curated, entities)
    }

    private fun observe(query: () -> Flow<List<StationEntity>>): Flow<List<Station>> = flow {
        ensureSeeded()
        emitAll(query().map { list -> list.map { it.toStation() } })
    }.flowOn(Dispatchers.Default) // tysiące stacji z JSON-em — nie na wątku interfejsu

    private suspend fun <T> attempt(errors: MutableList<String>, what: String, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Odświeżanie: $what", e)
        errors += what
        null
    }

    private companion object {
        const val TAG = "StationRepository"
        const val BUNDLED_ASSET = "stations.json"
        const val RECENTS_SHOWN = 20
        const val RECENTS_KEPT = 50
        const val SEARCH_LIMIT = 100
        const val POSITIONS_PER_COUNTRY = 10_000
        const val CURATED_TTL_MS = 6 * 60 * 60 * 1000L
        const val DISCOVER_TTL_MS = 24 * 60 * 60 * 1000L
    }
}
