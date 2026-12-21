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
import io.github.rzezimioszek.powerradio.core.model.Station
import io.github.rzezimioszek.powerradio.core.model.StationCatalog
import io.github.rzezimioszek.powerradio.core.model.StationSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
    override val favorites: Flow<List<Station>> = observe { dao.observeFavorites() }
    override val recents: Flow<List<Station>> = observe { dao.observeRecents(RECENTS_SHOWN) }
    override val favoriteIds: Flow<Set<String>> = dao.observeFavoriteIds().map { it.toSet() }

    override fun search(query: String): Flow<List<Station>> {
        val key = StationText.searchKey(query)
        if (key.isEmpty()) return flowOf(emptyList())
        return observe { dao.search(key, SEARCH_LIMIT) }
    }

    override suspend fun station(id: String): Station? {
        ensureSeeded()
        return dao.get(id)?.toStation()
    }

    override suspend fun toggleFavorite(id: String) {
        if (dao.isFavorite(id)) dao.removeFavorite(id) else dao.addFavorite(FavoriteEntity(id, System.currentTimeMillis()))
    }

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
            val stale = now - prefs.discoverRefreshedAt() > DISCOVER_TTL_MS
            if (force || stale || dao.count(StationSource.RadioBrowser) == 0) refreshDiscover(now) else null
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

    private suspend fun refreshDiscover(now: Long): Int {
        val discovered = radioBrowser.polishStations()
        if (discovered.isEmpty()) return 0 // nie czyścimy katalogu przy pustej odpowiedzi
        val curated = dao.getBySource(StationSource.Curated).map { it.toStation() }
        val unique = StationMerger.discoverWithoutDuplicates(curated, discovered)
        dao.replaceSource(StationSource.RadioBrowser, unique.mapIndexed { index, station -> station.toEntity(index) })
        prefs.setDiscoverRefreshedAt(now)
        return unique.size
    }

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
    }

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
        const val CURATED_TTL_MS = 6 * 60 * 60 * 1000L
        const val DISCOVER_TTL_MS = 24 * 60 * 60 * 1000L
    }
}
