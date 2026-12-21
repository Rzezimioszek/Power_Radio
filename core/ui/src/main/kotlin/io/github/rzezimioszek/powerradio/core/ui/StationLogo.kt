package io.github.rzezimioszek.powerradio.core.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.rzezimioszek.powerradio.core.model.Station
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Logotyp stacji (z `stations.json` albo z Radio Browser). Do czasu wczytania — i gdy logo
 * nie ma lub się nie wczyta — inicjały na kolorze wyliczonym z id stacji.
 */
@Composable
fun StationLogo(station: Station, size: Dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(size / 5)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(colorFor(station.id)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initials(station.name),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value / 2.8f).sp,
            style = MaterialTheme.typography.titleLarge,
        )
        val logo = station.logo
        if (logo != null) {
            val context = LocalContext.current
            val px = with(LocalDensity.current) { size.roundToPx() }
            // Stały rozmiar żądania: obraz wczytuje się, zanim zostanie narysowany.
            val request = remember(logo, px) { ImageRequest.Builder(context).data(logo).size(px).build() }
            val painter = rememberAsyncImagePainter(request)
            val state by painter.state.collectAsState()
            val look = rememberLogoLook(logo)
            if (state is AsyncImagePainter.State.Success && look != null) {
                Image(
                    painter = painter,
                    contentDescription = null,
                    contentScale = if (look is LogoLook.Photo) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            when (look) {
                                is LogoLook.Solid -> look.background
                                LogoLook.Transparent, LogoLook.Photo -> Color.White
                            },
                        )
                        // Tylko logo bez własnego tła potrzebuje marginesu na białej karcie.
                        .padding(if (look == LogoLook.Transparent) size / 10 else 0.dp),
                )
            }
        }
    }
}

/** Jak wypełnić kafelek logotypem — zależy od tego, co jest na brzegach obrazka. */
private sealed interface LogoLook {
    /** Jednolite tło (np. żółty kwadrat RMF): kafelek w tym kolorze, logo bez ramki. */
    data class Solid(val background: Color) : LogoLook

    /** Przezroczyste tło: logo na białej karcie z marginesem. */
    data object Transparent : LogoLook

    /** Różne kolory przy brzegach (zdjęcie, grafika do krawędzi): kadrujemy na cały kafelek. */
    data object Photo : LogoLook
}

/** Wyniki analizy wspólne dla całej aplikacji — przewijana lista nie liczy ich od nowa. */
private val logoLooks = java.util.concurrent.ConcurrentHashMap<String, LogoLook>()

@Composable
private fun rememberLogoLook(url: String): LogoLook? {
    val context = LocalContext.current
    val look by produceState(logoLooks[url], url) {
        if (value != null) return@produceState
        val request = ImageRequest.Builder(context).data(url).size(LOOK_SIZE).allowHardware(false).build()
        val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
        val result = if (bitmap == null) LogoLook.Transparent else withContext(Dispatchers.Default) { analyzeEdges(bitmap) }
        logoLooks[url] = result
        value = result
    }
    return look
}

/** Bada pierścień pikseli tuż przy krawędziach obrazka. */
private fun analyzeEdges(bitmap: android.graphics.Bitmap): LogoLook {
    val w = bitmap.width
    val h = bitmap.height
    if (w < 4 || h < 4) return LogoLook.Transparent
    val inset = maxOf(1, minOf(w, h) / 32)
    val samples = ArrayList<Int>()
    for (x in inset until w - inset) {
        samples += bitmap.getPixel(x, inset)
        samples += bitmap.getPixel(x, h - 1 - inset)
    }
    for (y in inset until h - inset) {
        samples += bitmap.getPixel(inset, y)
        samples += bitmap.getPixel(w - 1 - inset, y)
    }
    val opaque = samples.filter { android.graphics.Color.alpha(it) >= 200 }
    if (opaque.size < samples.size * 0.7) return LogoLook.Transparent
    // Dominujący kolor brzegu (zaokrąglony, żeby szum kompresji JPEG nie rozbijał grup).
    val dominant = opaque.groupingBy { it and 0xF0F0F0 }.eachCount().maxBy { it.value }.key
    val near = opaque.filter { colorDistance(it, dominant) < 48 }
    if (near.size < samples.size * 0.85) return LogoLook.Photo
    val r = near.map { android.graphics.Color.red(it) }.average().toInt()
    val g = near.map { android.graphics.Color.green(it) }.average().toInt()
    val b = near.map { android.graphics.Color.blue(it) }.average().toInt()
    return LogoLook.Solid(Color(r, g, b))
}

private fun colorDistance(a: Int, b: Int): Int =
    kotlin.math.abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) +
        kotlin.math.abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) +
        kotlin.math.abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b))

private const val LOOK_SIZE = 96

/**
 * Kolor przewodni stacji: żywy kolor z logotypu (Palette), a bez logo — kolor inicjałów.
 * Służy do subtelnego tła odtwarzacza.
 */
@Composable
fun rememberStationColor(station: Station): Color {
    val fallback = colorFor(station.id)
    val context = LocalContext.current
    val color by produceState(fallback, station.id, station.logo) {
        value = fallback
        val logo = station.logo ?: return@produceState
        val request = ImageRequest.Builder(context).data(logo).size(PALETTE_SIZE).allowHardware(false).build()
        val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
            ?: return@produceState
        val palette = withContext(Dispatchers.Default) { Palette.from(bitmap).generate() }
        val swatch = palette.vibrantSwatch ?: palette.mutedSwatch ?: palette.dominantSwatch ?: return@produceState
        // Czerń i biel (np. logo Radia 357) nie nadają się na poświatę — zostaje kolor zastępczy.
        val candidate = Color(swatch.rgb)
        if (candidate.luminance() in 0.04f..0.85f) value = candidate
    }
    return color
}

private const val PALETTE_SIZE = 128

internal fun initials(name: String): String {
    val words = name.split(' ').filter { it.isNotBlank() }
    // „Radio 357” → „357”, „RMF FM” → „RF”, „Polskie Radio Trójka” → „PT”
    val meaningful = words.filterNot { it.equals("radio", ignoreCase = true) }.ifEmpty { words }
    val digits = meaningful.firstOrNull { it.all(Char::isDigit) }
    if (digits != null) return digits.take(3)
    return meaningful.take(2).joinToString("") { it.first().uppercase() }
}

private val palette = listOf(
    Color(0xFFE53935), Color(0xFF8E24AA), Color(0xFF3949AB), Color(0xFF039BE5),
    Color(0xFF00897B), Color(0xFF7CB342), Color(0xFFF4511E), Color(0xFF6D4C41),
)

private fun colorFor(id: String): Color = palette[Math.floorMod(id.hashCode(), palette.size)]
