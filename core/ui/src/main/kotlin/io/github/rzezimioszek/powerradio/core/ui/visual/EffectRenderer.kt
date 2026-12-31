package io.github.rzezimioszek.powerradio.core.ui.visual

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.util.Log
import io.github.rzezimioszek.powerradio.core.model.WaveformSource
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Kształt rysowany z dźwięku w każdej klatce. */
internal enum class WaveShape { Circle, Line, Bottom, DoubleLine }

/**
 * Przepis na efekt. Obraz z poprzedniej klatki jest lekko powiększany, obracany i przygaszany,
 * a na wierzch trafia świeża fala dźwięku — stąd smugi i tunele.
 * Prędkości dotyczą jednej klatki przy 60 Hz.
 */
internal class EffectRecipe(
    val shape: WaveShape,
    val zoom: Float = 1f,
    val bassZoom: Float = 0f,
    val rotation: Float = 0f,
    val swirl: Float = 0f,
    val warp: Float = 0f,
    val shiftY: Float = 0f,
    val decay: Float = 0.965f,
    /** Jasność świeżej fali; mniej tam, gdzie kolejne fale nakładają się na siebie. */
    val glow: Float = 1f,
    /** Liczba odbić lustrzanych (0 = zwykły obraz). */
    val mirrors: Float = 0f,
    val hue: Float = 0f,
    /** Zakres, w którym wędruje barwa; 1 = całe koło. */
    val hueRange: Float = 1f,
)

/**
 * Rysuje efekty pełnoekranowe w OpenGL ES 2. Obraz powstaje w mniejszej teksturze, więc nadąża
 * też telewizor 4K. Nic nie błyska całym ekranem w rytm muzyki (bezpieczeństwo osób z epilepsją):
 * bas zmienia tylko ruch i rozmiar fali.
 */
internal class EffectRenderer(source: WaveformSource) : GLSurfaceView.Renderer {

    @Volatile var recipe: EffectRecipe? = null

    private val analyzer = SpectrumAnalyzer(source)
    private var warpProgram = 0
    private var lineProgram = 0
    private var showProgram = 0
    private val textures = IntArray(2)
    private val framebuffers = IntArray(2)
    private var current = 0
    private var ready = false
    private var screenWidth = 1
    private var screenHeight = 1
    private var width = 1
    private var height = 1
    private var lastNanos = 0L
    private var time = 0f

    private val quad = floatBuffer(8).apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).position(0) }
    private val px = FloatArray(POINTS)
    private val py = FloatArray(POINTS)
    private val strip = FloatArray(POINTS * 2 * 3)
    private val stripBuffer = floatBuffer(strip.size)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // Nowy kontekst: poprzednie tekstury i programy już nie istnieją.
        ready = false
        warpProgram = program(QUAD_VERTEX, WARP_FRAGMENT)
        lineProgram = program(LINE_VERTEX, LINE_FRAGMENT)
        showProgram = program(QUAD_VERTEX, SHOW_FRAGMENT)
        textures.fill(0)
        framebuffers.fill(0)
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        screenWidth = w
        screenHeight = h
        val scale = minOf(1f, MAX_SIDE / maxOf(w, h).toFloat())
        width = maxOf(1, (w * scale).toInt())
        height = maxOf(1, (h * scale).toInt())
        if (textures[0] != 0) {
            GLES20.glDeleteTextures(2, textures, 0)
            GLES20.glDeleteFramebuffers(2, framebuffers, 0)
        }
        GLES20.glGenTextures(2, textures, 0)
        GLES20.glGenFramebuffers(2, framebuffers, 0)
        ready = warpProgram != 0 && lineProgram != 0 && showProgram != 0
        for (i in 0..1) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[i])
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffers[i])
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, textures[i], 0)
            if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) ready = false
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        }
        lastNanos = 0L
    }

    override fun onDrawFrame(gl: GL10?) {
        val recipe = recipe
        if (!ready || recipe == null) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            GLES20.glClearColor(0f, 0f, 0f, 1f)
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
            return
        }
        val now = System.nanoTime()
        val dt = if (lastNanos == 0L) 1 / 60f else ((now - lastNanos) / 1e9f).coerceAtMost(0.1f)
        // Ekran 120 Hz: obraz liczymy ok. 60 razy na sekundę, resztę klatek tylko powtarzamy.
        if (lastNanos == 0L || dt >= 0.012f) {
            lastNanos = now
            time += dt
            analyzer.update(dt)
            GLES20.glDisable(GLES20.GL_BLEND)
            warpPrevious(recipe, dt * 60)
            drawWave(recipe)
        }
        show(recipe)
    }

    /** Poprzednia klatka po przekształceniu trafia do drugiej tekstury. */
    private fun warpPrevious(recipe: EffectRecipe, frames: Float) {
        val next = 1 - current
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffers[next])
        GLES20.glViewport(0, 0, width, height)
        GLES20.glUseProgram(warpProgram)
        bindTexture(warpProgram, textures[current])
        val zoom = (recipe.zoom + recipe.bassZoom * analyzer.bass).pow(frames)
        uniform(warpProgram, "uZoom", 1 / zoom)
        uniform(warpProgram, "uRotation", (recipe.rotation * sin(time * 0.13f) + recipe.rotation * 0.4f) * frames)
        uniform(warpProgram, "uSwirl", recipe.swirl * frames)
        uniform(warpProgram, "uWarp", recipe.warp * frames)
        uniform(warpProgram, "uShiftY", recipe.shiftY * frames)
        uniform(warpProgram, "uTime", time)
        uniform(warpProgram, "uAspect", width / height.toFloat())
        uniform(warpProgram, "uDecay", recipe.decay.pow(frames))
        drawQuad(warpProgram)
        current = next
    }

    /** Dorysowuje falę do bieżącej tekstury, rozjaśniając to, co pod nią. */
    private fun drawWave(recipe: EffectRecipe) {
        GLES20.glUseProgram(lineProgram)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
        val hue = recipe.hue + recipe.hueRange * (0.5f + 0.5f * sin(time * 0.11f))
        val strength = (0.25f + analyzer.level * 1.2f).coerceAtMost(0.9f) * recipe.glow
        when (recipe.shape) {
            WaveShape.Circle -> wave(hue, strength, closed = true) { t, s ->
                val radius = 0.32f + 0.18f * analyzer.bass + 0.22f * s
                val angle = t * 2 * PI.toFloat() + time * 0.2f
                point(cos(angle) * radius, sin(angle) * radius)
            }
            WaveShape.Line -> wave(hue, strength) { t, s ->
                val angle = time * 0.25f
                val x = (t - 0.5f) * 2.4f
                val y = s * 0.55f
                point(x * cos(angle) - y * sin(angle), x * sin(angle) + y * cos(angle))
            }
            WaveShape.Bottom -> wave(hue, strength) { t, s ->
                point((t - 0.5f) * 2 * aspect(), -0.85f * tallness() + 0.55f * spectrumAt(t) + 0.06f * s)
            }
            WaveShape.DoubleLine -> {
                wave(hue, strength) { t, s -> point((t - 0.5f) * 2 * aspect(), 0.35f * sin(time * 0.31f) + 0.45f * s) }
                wave(hue + 0.18f, strength) { t, s -> point((t - 0.5f) * 2 * aspect(), -0.35f * sin(time * 0.23f) - 0.45f * s) }
            }
        }
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun aspect() = maxOf(1f, width / height.toFloat())

    private fun tallness() = maxOf(1f, height / width.toFloat())

    private fun spectrumAt(t: Float): Float {
        // Bas w środku ekranu, wysokie tony po bokach.
        val position = kotlin.math.abs(t - 0.5f) * 2 * (analyzer.barCount - 1)
        val i = position.toInt().coerceAtMost(analyzer.barCount - 2)
        val f = position - i
        return analyzer.bars[i] * (1 - f) + analyzer.bars[i + 1] * f
    }

    private var pointIndex = 0

    private fun point(x: Float, y: Float) {
        px[pointIndex] = x
        py[pointIndex] = y
    }

    private inline fun wave(hue: Float, strength: Float, closed: Boolean = false, place: (t: Float, sample: Float) -> Unit) {
        val start = triggerIndex(analyzer.wave)
        val step = SCOPE_SAMPLES / POINTS
        for (i in 0 until POINTS) {
            pointIndex = i
            var sample = 0f
            for (k in 0 until step) sample += analyzer.wave[start + i * step + k]
            sample /= step
            // Końce fali schodzą do zera: linia nie urywa się, a okrąg domyka się bez uskoku.
            val t = i / (POINTS - 1f)
            val fade = minOf(1f, minOf(t, 1 - t) * 10)
            place(t, sample * fade)
        }
        if (closed) {
            px[POINTS - 1] = px[0]
            py[POINTS - 1] = py[0]
        }
        drawStrip(hue, strength * 0.35f, LINE_WIDTH * 3.5f)
        drawStrip(hue, strength, LINE_WIDTH)
    }

    /** Linia jako wstążka trójkątów — grubość linii w OpenGL ES bywa ograniczona do 1 piksela. */
    private fun drawStrip(hue: Float, alpha: Float, thickness: Float) {
        for (i in 0 until POINTS) {
            val a = maxOf(0, i - 1)
            val b = minOf(POINTS - 1, i + 1)
            val dx = px[b] - px[a]
            val dy = py[b] - py[a]
            val length = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-5f)
            val nx = -dy / length * thickness
            val ny = dx / length * thickness
            val s = i * 6
            strip[s] = px[i] + nx
            strip[s + 1] = py[i] + ny
            strip[s + 2] = 1f
            strip[s + 3] = px[i] - nx
            strip[s + 4] = py[i] - ny
            strip[s + 5] = -1f
        }
        stripBuffer.position(0)
        stripBuffer.put(strip).position(0)
        val color = hsv(hue)
        GLES20.glUniform4f(GLES20.glGetUniformLocation(lineProgram, "uColor"), color[0], color[1], color[2], alpha)
        // Współrzędne fali są proporcjonalne do krótszego boku, więc okrąg pozostaje okręgiem.
        val short = minOf(width, height).toFloat()
        GLES20.glUniform2f(GLES20.glGetUniformLocation(lineProgram, "uScale"), short / width, short / height)
        val position = GLES20.glGetAttribLocation(lineProgram, "aPosition")
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 3, GLES20.GL_FLOAT, false, 0, stripBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, POINTS * 2)
        GLES20.glDisableVertexAttribArray(position)
    }

    private fun show(recipe: EffectRecipe) {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        GLES20.glViewport(0, 0, screenWidth, screenHeight)
        GLES20.glUseProgram(showProgram)
        bindTexture(showProgram, textures[current])
        uniform(showProgram, "uMirrors", recipe.mirrors)
        uniform(showProgram, "uAspect", screenWidth / screenHeight.toFloat())
        uniform(showProgram, "uTime", time)
        drawQuad(showProgram)
    }

    private fun bindTexture(program: Int, texture: Int) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture)
        GLES20.glUniform1i(GLES20.glGetUniformLocation(program, "uTexture"), 0)
    }

    private fun uniform(program: Int, name: String, value: Float) =
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, name), value)

    private fun drawQuad(program: Int) {
        val position = GLES20.glGetAttribLocation(program, "aPosition")
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(position)
    }

    private fun program(vertex: String, fragment: String): Int {
        val program = GLES20.glCreateProgram()
        listOf(GLES20.GL_VERTEX_SHADER to vertex, GLES20.GL_FRAGMENT_SHADER to fragment).forEach { (type, code) ->
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, code)
            GLES20.glCompileShader(shader)
            GLES20.glAttachShader(program, shader)
        }
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        if (status[0] == GLES20.GL_TRUE) return program
        Log.e("EffectRenderer", "Shader: ${GLES20.glGetProgramInfoLog(program)}")
        GLES20.glDeleteProgram(program)
        return 0
    }

    private fun hsv(hue: Float): FloatArray {
        fun channel(offset: Float): Float {
            val h = (hue + offset).mod(1f) * 6
            return 0.2f + 0.8f * (kotlin.math.abs(h - 3) - 1).coerceIn(0f, 1f)
        }
        return floatArrayOf(channel(0f), channel(2 / 3f), channel(1 / 3f))
    }

    private companion object {
        const val MAX_SIDE = 960
        const val POINTS = 256
        const val LINE_WIDTH = 0.006f

        fun floatBuffer(size: Int) = ByteBuffer.allocateDirect(size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

        const val PRECISION = """
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
        """

        const val QUAD_VERTEX = """
            attribute vec2 aPosition;
            varying vec2 vUv;
            void main() {
                vUv = aPosition * 0.5 + 0.5;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """

        const val WARP_FRAGMENT = PRECISION + """
            varying vec2 vUv;
            uniform sampler2D uTexture;
            uniform float uZoom, uRotation, uSwirl, uWarp, uShiftY, uTime, uAspect, uDecay;
            void main() {
                vec2 p = (vUv - 0.5) * vec2(uAspect, 1.0);
                float r = length(p);
                float a = uRotation + uSwirl * (0.6 - r);
                p = mat2(cos(a), sin(a), -sin(a), cos(a)) * p * uZoom;
                p += uWarp * vec2(sin(p.y * 7.0 + uTime * 0.9), cos(p.x * 6.0 - uTime * 0.7));
                p.y -= uShiftY;
                vec2 uv = p / vec2(uAspect, 1.0) + 0.5;
                vec3 c = texture2D(uTexture, uv).rgb * uDecay - 0.004;
                // Spoza obrazu nic nie wpływa — inaczej krawędzie zostawiałyby pasy.
                vec2 inside = step(vec2(0.0), uv) * step(uv, vec2(1.0));
                gl_FragColor = vec4(max(c, 0.0) * inside.x * inside.y, 1.0);
            }
        """

        const val LINE_VERTEX = """
            attribute vec3 aPosition;
            uniform vec2 uScale;
            varying float vEdge;
            void main() {
                vEdge = aPosition.z;
                gl_Position = vec4(aPosition.xy * uScale, 0.0, 1.0);
            }
        """

        const val LINE_FRAGMENT = PRECISION + """
            varying float vEdge;
            uniform vec4 uColor;
            void main() {
                gl_FragColor = vec4(uColor.rgb, uColor.a * (1.0 - vEdge * vEdge));
            }
        """

        const val SHOW_FRAGMENT = PRECISION + """
            varying vec2 vUv;
            uniform sampler2D uTexture;
            uniform float uMirrors, uAspect, uTime;
            void main() {
                vec2 uv = vUv;
                if (uMirrors > 0.5) {
                    vec2 p = (vUv - 0.5) * vec2(uAspect, 1.0);
                    float sector = 6.2831853 / uMirrors;
                    float a = mod(atan(p.y, p.x) + uTime * 0.05, sector);
                    a = abs(a - sector * 0.5);
                    p = length(p) * vec2(cos(a), sin(a)) * min(1.0, 1.0 / max(uAspect, 1.0 / uAspect) + 0.25);
                    // Poza brzegiem obraz odbija się jak w lustrze — ucięty zostawiałby jednolite pasy.
                    uv = 1.0 - abs(mod(p / vec2(uAspect, 1.0) + 0.5, 2.0) - 1.0);
                }
                vec3 c = texture2D(uTexture, uv).rgb;
                gl_FragColor = vec4(c * (1.15 - 0.15 * c), 1.0);
            }
        """
    }
}
