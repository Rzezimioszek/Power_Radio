package io.github.rzezimioszek.powerradio

import android.content.ComponentName
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.session.legacy.MediaBrowserCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.rzezimioszek.powerradio.core.player.PlaybackService
import io.github.rzezimioszek.powerradio.core.player.StationCommands
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Łączy się z [PlaybackService] tak jak Android Auto — przez systemowy (starszy) [MediaBrowser]
 * i [MediaController] — i sprawdza drzewo przeglądania, wyszukiwanie, polecenia głosowe
 * i przyciski dodatkowe. Gra dźwięk (uruchamiać na emulatorze).
 */
@RunWith(AndroidJUnit4::class)
class AutoBrowseTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val main = Handler(Looper.getMainLooper())
    private lateinit var browser: MediaBrowser
    private lateinit var controller: MediaController

    @Before
    fun connect() {
        val connected = CompletableFuture<Unit>()
        main.post {
            browser = MediaBrowser(
                context,
                ComponentName(context, PlaybackService::class.java),
                object : MediaBrowser.ConnectionCallback() {
                    override fun onConnected() { connected.complete(Unit) }
                    override fun onConnectionFailed() { connected.completeExceptionally(AssertionError("Brak połączenia")) }
                },
                Bundle(),
            )
            browser.connect()
        }
        connected.get(TIMEOUT, TimeUnit.SECONDS)
        controller = MediaController(context, browser.sessionToken)
    }

    @After
    fun disconnect() {
        controller.transportControls.pause()
        main.post { browser.disconnect() }
    }

    @Test
    fun drzewoWyszukiwanieIPoleceniaJakWAuto() {
        assertEquals("root", browser.root)
        assertTrue("Brak obsługi wyszukiwania", browser.extras!!.getBoolean("android.media.browse.SEARCH_SUPPORTED"))

        val tabs = children("root")
        log("root", tabs)
        assertEquals(listOf("favorites", "curated", "recents", "genres"), tabs.map { it.mediaId })
        assertTrue(tabs.all { it.isBrowsable })

        val curated = children("curated")
        log("curated", curated)
        assertTrue(curated.size >= 5)
        assertTrue(curated.all { it.isPlayable && it.mediaId!!.startsWith("curated|") })
        val withArt = curated.count { it.description.iconBitmap != null || it.description.iconUri != null }
        Log.i(TAG, "logotypy w Polecanych: $withArt/${curated.size}")

        val genres = children("genres")
        log("genres", genres)
        assertTrue(genres.isNotEmpty())
        // Foldery krajów są tylko, gdy w „Odkrywaj” wybrano zagraniczne.
        genres.filter { it.mediaId!!.startsWith("country/") }.forEach { country ->
            val stations = children(country.mediaId!!)
            log(country.mediaId!!, stations.take(3))
            assertTrue(stations.isNotEmpty())
        }
        val rock = children(genres.first { it.description.title == "Rock" }.mediaId!!)
        log("genre/rock", rock)
        assertTrue(rock.any { it.mediaId!!.endsWith("|radio357") })

        val found = search("357")
        Log.i(TAG, "search 357: " + found.joinToString { "${it.mediaId} (${it.description.title})" })
        assertTrue(found.any { it.mediaId!!.endsWith("|radio357") })

        // Wybór stacji z folderu → kolejka = cały folder, start na wybranej stacji.
        val second = curated[1]
        controller.transportControls.playFromMediaId(second.mediaId, null)
        val stationId = second.mediaId!!.substringAfter('|')
        awaitMediaId(stationId)
        assertEquals(curated.size, controller.queue?.size)

        // „Hej Google, włącz Trójkę w Power Radio”.
        controller.transportControls.playFromSearch("Trójka", null)
        awaitMediaId("pr3")

        // Przyciski serca i wyłącznika w Auto to akcje niestandardowe stanu odtwarzania.
        val actions = controller.playbackState!!.customActions.map { it.action }
        Log.i(TAG, "akcje: $actions")
        assertTrue(StationCommands.TOGGLE_FAVORITE in actions)
        assertTrue(StationCommands.CYCLE_SLEEP_TIMER in actions)

        // Wyłącznik czasowy: koniec trafia do extras sesji, 0 go wyłącza.
        controller.transportControls.sendCustomAction(StationCommands.CYCLE_SLEEP_TIMER, Bundle())
        awaitUntil("wyłącznik włączony") { (controller.extras?.getLong(StationCommands.EXTRA_SLEEP_ENDS_AT) ?: 0) > 0 }
        val endsAt = controller.extras!!.getLong(StationCommands.EXTRA_SLEEP_ENDS_AT)
        val minutes = (endsAt - System.currentTimeMillis()) / 60_000.0
        Log.i(TAG, "wyłącznik za %.1f min".format(minutes))
        assertTrue(minutes in 14.0..15.1)
        controller.transportControls.sendCustomAction(
            StationCommands.SET_SLEEP_TIMER,
            Bundle().apply { putInt(StationCommands.ARG_MINUTES, 0) },
        )
        awaitUntil("wyłącznik wyłączony") { controller.extras?.containsKey(StationCommands.EXTRA_SLEEP_ENDS_AT) != true }
    }

    /** Wyłącznik po minucie: ostatnie 30 s wycisza, potem pauza (test trwa ~70 s). */
    @Test
    fun wylacznikWyciszaIZatrzymuje() {
        controller.transportControls.playFromMediaId("curated|tokfm", null)
        awaitUntil("gra") { controller.playbackState?.state == PlaybackState.STATE_PLAYING }
        controller.transportControls.sendCustomAction(
            StationCommands.SET_SLEEP_TIMER,
            Bundle().apply { putInt(StationCommands.ARG_MINUTES, 1) },
        )
        Thread.sleep(45_000)
        assertEquals("w trakcie wyciszania nadal gra", PlaybackState.STATE_PLAYING, controller.playbackState?.state)
        awaitUntil("pauza po wyłączniku", timeoutSeconds = 30) { controller.playbackState?.state == PlaybackState.STATE_PAUSED }
        assertTrue(controller.extras?.containsKey(StationCommands.EXTRA_SLEEP_ENDS_AT) != true)
    }

    private fun children(parentId: String): List<MediaBrowser.MediaItem> {
        val result = CompletableFuture<List<MediaBrowser.MediaItem>>()
        main.post {
            browser.subscribe(
                parentId,
                object : MediaBrowser.SubscriptionCallback() {
                    override fun onChildrenLoaded(parentId: String, children: List<MediaBrowser.MediaItem>) {
                        result.complete(children)
                        browser.unsubscribe(parentId)
                    }
                    override fun onError(parentId: String) { result.completeExceptionally(AssertionError("Błąd: $parentId")) }
                },
            )
        }
        return result.get(TIMEOUT, TimeUnit.SECONDS)
    }

    /** Wyszukiwanie ma tylko MediaBrowserCompat (z niego korzysta Android Auto). */
    @Suppress("RestrictedApi")
    private fun search(query: String): List<MediaBrowserCompat.MediaItem> {
        val connected = CompletableFuture<Unit>()
        lateinit var compat: MediaBrowserCompat
        main.post {
            compat = MediaBrowserCompat(
                context,
                ComponentName(context, PlaybackService::class.java),
                object : MediaBrowserCompat.ConnectionCallback() {
                    override fun onConnected() { connected.complete(Unit) }
                    override fun onConnectionFailed() { connected.completeExceptionally(AssertionError("Brak połączenia")) }
                },
                null,
            )
            compat.connect()
        }
        connected.get(TIMEOUT, TimeUnit.SECONDS)
        val result = CompletableFuture<List<MediaBrowserCompat.MediaItem>>()
        main.post {
            compat.search(
                query,
                null,
                object : MediaBrowserCompat.SearchCallback() {
                    override fun onSearchResult(query: String, extras: Bundle?, items: List<MediaBrowserCompat.MediaItem>) {
                        result.complete(items)
                    }
                    override fun onError(query: String, extras: Bundle?) { result.completeExceptionally(AssertionError("Błąd wyszukiwania")) }
                },
            )
        }
        return try {
            result.get(TIMEOUT, TimeUnit.SECONDS)
        } finally {
            main.post { compat.disconnect() }
        }
    }

    private fun awaitMediaId(id: String) = awaitUntil("gra $id") {
        controller.metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID) == id
    }

    private fun awaitUntil(what: String, timeoutSeconds: Long = TIMEOUT, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutSeconds * 1000
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError(
                "Nie doczekano się: $what (gra: ${controller.metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)})",
            )
            Thread.sleep(100)
        }
    }

    private fun log(name: String, items: List<MediaBrowser.MediaItem>) =
        Log.i(TAG, "$name: " + items.joinToString { "${it.mediaId} (${it.description.title})" })

    private companion object {
        const val TAG = "AutoBrowseTest"
        const val TIMEOUT = 20L
    }
}
