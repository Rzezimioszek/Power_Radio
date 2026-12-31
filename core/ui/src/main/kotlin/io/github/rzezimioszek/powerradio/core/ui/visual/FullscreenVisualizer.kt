package io.github.rzezimioszek.powerradio.core.ui.visual

import android.opengl.GLSurfaceView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.rzezimioszek.powerradio.core.model.WaveformSource

/** Efekty pełnoekranowe w kolejności przełączania. */
enum class VisualEffect(val label: String, internal val recipe: EffectRecipe?) {
    Nebula("Mgławica", EffectRecipe(WaveShape.Circle, zoom = 1.012f, bassZoom = 0.02f, rotation = 0.012f, warp = 0.0025f, decay = 0.972f)),
    Tunnel("Tunel", EffectRecipe(WaveShape.Circle, zoom = 1.045f, bassZoom = 0.03f, rotation = 0.02f, decay = 0.975f, hue = 0.5f, hueRange = 0.5f)),
    Kaleidoscope("Kalejdoskop", EffectRecipe(WaveShape.Line, zoom = 1.02f, rotation = 0.015f, warp = 0.002f, decay = 0.955f, glow = 0.55f, mirrors = 8f)),
    Fire("Ogień", EffectRecipe(WaveShape.Bottom, zoom = 1.002f, warp = 0.0022f, shiftY = 0.009f, decay = 0.966f, hue = 0f, hueRange = 0.11f)),
    Whirl("Wir", EffectRecipe(WaveShape.Line, zoom = 0.985f, bassZoom = -0.01f, swirl = 0.07f, decay = 0.97f, hue = 0.7f, hueRange = 0.5f)),
    Aurora("Zorza", EffectRecipe(WaveShape.DoubleLine, zoom = 1.004f, warp = 0.004f, decay = 0.978f, hue = 0.3f, hueRange = 0.4f)),
    Bars("Słupki", null),
    Scope("Fala", null),
    ;

    fun next() = entries[(ordinal + 1) % entries.size]
    fun previous() = entries[(ordinal - 1).mod(entries.size)]
}

@Composable
fun FullscreenVisualizer(effect: VisualEffect, source: WaveformSource, isPlaying: Boolean, modifier: Modifier = Modifier) {
    val recipe = effect.recipe
    if (recipe == null) {
        VisualizerView(
            mode = if (effect == VisualEffect.Scope) VisualMode.Scope else VisualMode.Bars,
            source = source,
            isPlaying = isPlaying,
            modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 48.dp),
            barCount = 32,
        )
        return
    }
    val context = LocalContext.current
    val renderer = remember(source) { EffectRenderer(source) }
    renderer.recipe = recipe
    val view = remember(renderer) {
        GLSurfaceView(context).apply {
            setEGLContextClientVersion(2)
            preserveEGLContextOnPause = true
            setRenderer(renderer)
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(view, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) view.onResume()
            if (event == Lifecycle.Event.ON_STOP) view.onPause()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    AndroidView(factory = { view }, modifier = modifier.fillMaxSize())
}
