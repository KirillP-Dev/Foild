package dev.foilcards

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** A card, or the card under a sticker, ready to draw. [marks] is false when the picture already has the marks of step-and-compleat foil in it. */
class Layer(val image: Bitmap, val map: Bitmap, val foil: Foil, val marks: Boolean = true)

/** How far past the card's edges a loose sticker can be seen, in parts of the card. */
private const val BLEED = 0.6f

private const val FLIP_NANOS = 1_600_000_000L

class FoilRenderer(
    private val assets: AssetManager,
    private val background: Int,
    private val requestRender: () -> Unit,
    private val onError: () -> Unit,
) : GLSurfaceView.Renderer {
    private class Shown(val card: Layer, val under: Layer?, val back: Layer?) {
        @Volatile var flips = 0
        @Volatile var flippedAt = 0L

        fun turned(now: Long): Float {
            val t = ((now - flippedAt).toFloat() / FLIP_NANOS).coerceIn(0f, 1f)
            return if (flips == 0) 0f else PI.toFloat() * ((flips - 1) % 2 + t * t * (3 - 2 * t))
        }

        fun turning(now: Long) = flips > 0 && now - flippedAt < FLIP_NANOS

        /** No two real cards are cut from the foil sheet in the same place. */
        val offsetX = Random.nextFloat() * 100
        val offsetY = Random.nextFloat() * 100
        /** Strips on the sheet stand upright on the card, or lean up to 60 degrees to either side. */
        val angle = PI.toFloat() * (0.5f + (Random.nextFloat() * 2 - 1) / 3)
    }

    @Volatile private var shown: Shown? = null
    @Volatile private var phoneX = 0f
    @Volatile private var phoneY = 0f
    @Volatile private var phoneTurn = 0f
    @Volatile private var lightX = 0f
    @Volatile private var lightY = 0f
    @Volatile private var brightness = 1f
    @Volatile private var peel = 0f
    /** One value for each [Tuning]. Replaced and never changed, because the GL thread reads it. */
    @Volatile private var tuned = FloatArray(Tuning.entries.size)
    @Volatile private var room = 0f
    @Volatile private var fingerX = 0f
    @Volatile private var fingerY = 0f

    // The rest is only touched on the GL thread.
    private var uploaded: Shown? = null
    private var program = 0
    private val uniforms = HashMap<String, Int>()
    /** Picture and map of the card, then of the card under it or its back. */
    private var textures = IntArray(4)
    private var width = 1
    private var height = 1
    /** How much of the lower end is kept free now. It follows [room], so the card glides there. */
    private var free = 0f
    private var tiltX = 0f
    private var tiltY = 0f
    private var turn = 0f
    private var leanX = 0f
    private var leanY = 0f

    fun show(card: Layer, under: Layer?, back: Layer?) { shown = Shown(card, under, back) }

    fun flip() {
        val card = shown ?: return
        val now = System.nanoTime()
        if (card.back == null || card.turning(now)) return
        card.flippedAt = now
        card.flips++
    }

    fun clear() { shown = null }

    /** How far the phone leans, about -1..1 on each axis, and its [turn] in radians. It moves the light and never the card itself. */
    fun setPhone(x: Float, y: Float, turn: Float) {
        phoneX = x
        phoneY = y
        phoneTurn = turn
    }

    /** Where the light rests, -1..1 on each axis, as seen on the screen now. It keeps that place in the room when the phone turns. */
    fun setLight(x: Float, y: Float) {
        val c = cos(phoneTurn)
        val s = sin(phoneTurn)
        lightX = x * c + y * s
        lightY = y * c - x * s
    }

    /** How bright the room is, 0..1. Only neon ink cards use it. */
    fun setBrightness(value: Float) { brightness = value }

    fun setPeel(value: Float) { peel = value }

    /** Changes the foil on the screen. 0 is normal. */
    fun tune(tuning: Tuning, value: Float) { tuned = tuned.copyOf().also { it[tuning.ordinal] = value } }

    /** Keeps this many pixels at the lower end free. The card glides out of the way and back. */
    fun setRoom(pixels: Float) { room = pixels }

    fun setFingerLean(x: Float, y: Float) {
        fingerX = x
        fingerY = y
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        uploaded = null
        uniforms.clear()
        program = try {
            link(assets.readText("shaders/foil.vert"), assets.readText("shaders/foil.frag"))
        } catch (e: IllegalStateException) {
            Log.e("Foild", "Shader failed", e)
            onError()
            0
        }
        textures = IntArray(4) { newTexture() }

        val corners = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer()
        corners.put(floatArrayOf(0f, 0f, 0f, 1f, 1f, 0f, 1f, 1f)).position(0)
        val buffer = IntArray(1)
        glGenBuffers(1, buffer, 0)
        glBindBuffer(GL_ARRAY_BUFFER, buffer[0])
        glBufferData(GL_ARRAY_BUFFER, 32, corners, GL_STATIC_DRAW)
        glEnableVertexAttribArray(0)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, 0)

        glClearColor(Color.red(background) / 255f, Color.green(background) / 255f, Color.blue(background) / 255f, 1f)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = width
        this.height = height
    }

    override fun onDrawFrame(gl: GL10?) {
        glClear(GL_COLOR_BUFFER_BIT)
        val current = shown ?: return
        if (program == 0) return
        if (current !== uploaded) {
            listOfNotNull(current.card, current.under ?: current.back).forEachIndexed { i, layer ->
                upload(textures[2 * i], layer.image)
                upload(textures[2 * i + 1], layer.map)
            }
            uploaded = current
        }

        // The shorter way round, also across half a turn.
        val turnLeft = atan2(sin(phoneTurn - turn), cos(phoneTurn - turn))
        turn += turnLeft * 0.3f
        val c = cos(turn)
        val s = sin(turn)
        val targetX = phoneX + lightX * c - lightY * s
        val targetY = phoneY + lightX * s + lightY * c
        tiltX += (targetX - tiltX) * 0.3f
        tiltY += (targetY - tiltY) * 0.3f
        leanX += (fingerX - leanX) * 0.18f
        leanY += (fingerY - leanY) * 0.18f

        free += (room - free) * 0.25f
        if (abs(room - free) < 1) free = room
        val space = (height - free.toInt()).coerceAtLeast(1)
        glViewport(0, height - space, width, space)

        // Fill the space while flat, and shrink a little to make room for corners that lean forward.
        val now = System.nanoTime()
        val turned = current.turned(now)
        val showsBack = current.back != null && cos(turned) < 0
        // Each side is drawn as if it was the front, turned by less than a quarter.
        val flip = if (showsBack) turned - PI.toFloat() else atan2(sin(turned), cos(turned))
        val scale = 0.98f - 0.08f * minOf(1f, abs(leanX) + abs(leanY)) - 0.14f * abs(sin(flip))
        val cardHeight = minOf(space.toFloat(), width * 88f / 63f) * scale
        glUseProgram(program)
        glUniform2f(uniform("uFit"), cardHeight * 63f / 88f / width, cardHeight / space)
        glUniform2f(uniform("uLean"), leanX, leanY)
        // Turning the card sweeps the light all the way across it.
        glUniform2f(uniform("uTilt"), tiltX - leanX - 1.6f * sin(flip), tiltY - leanY)
        glUniform1f(uniform("uFlip"), flip)
        glUniform2f(uniform("uTurn"), c, s)
        glUniform1f(uniform("uLight"), brightness)
        glUniform2f(uniform("uOffset"), current.offsetX, current.offsetY)
        glUniform2f(uniform("uGrain"), cos(current.angle), sin(current.angle))
        val peeled = if (current.under == null) 0f else peel
        if (current.under != null && peeled > 0) draw(current.under, 2, 0f, tuned = false)
        if (showsBack) draw(current.back, 2, 0f) else draw(current.card, 0, peeled)

        val left = abs(targetX - tiltX) + abs(targetY - tiltY) + abs(turnLeft) +
            abs(fingerX - leanX) + abs(fingerY - leanY)
        if (left > 0.002f || free != room || current.turning(now)) requestRender()
    }

    private fun draw(layer: Layer, texture: Int, peeled: Float, tuned: Boolean = true) {
        val values = this.tuned
        for (tuning in Tuning.entries) glUniform1f(uniform(tuning.uniform), if (tuned) values[tuning.ordinal] else 0f)
        glUniform1f(uniform("uPeel"), peeled)
        glUniform1f(uniform("uBleed"), if (peeled > 0) BLEED else 0f)
        glUniform1i(uniform("uMarks"), if (layer.marks) 1 else 0)
        glUniform1i(uniform("uFoil"), layer.foil.shaderId)
        bind(0, textures[texture], "uCard")
        bind(1, textures[texture + 1], "uMap")
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun uniform(name: String) = uniforms.getOrPut(name) { glGetUniformLocation(program, name) }

    private fun bind(unit: Int, texture: Int, name: String) {
        glActiveTexture(GL_TEXTURE0 + unit)
        glBindTexture(GL_TEXTURE_2D, texture)
        glUniform1i(uniform(name), unit)
    }

    private fun newTexture(): Int {
        val id = IntArray(1)
        glGenTextures(1, id, 0)
        glBindTexture(GL_TEXTURE_2D, id[0])
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        return id[0]
    }

    private fun upload(texture: Int, bitmap: Bitmap) {
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D, texture)
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, bitmap, 0)
        glGenerateMipmap(GL_TEXTURE_2D)
    }

    private fun link(vertex: String, fragment: String): Int {
        val id = glCreateProgram()
        for ((type, source) in listOf(GL_VERTEX_SHADER to vertex, GL_FRAGMENT_SHADER to fragment)) {
            val shader = glCreateShader(type)
            glShaderSource(shader, source)
            glCompileShader(shader)
            val ok = IntArray(1)
            glGetShaderiv(shader, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] == GL_TRUE) { glGetShaderInfoLog(shader) }
            glAttachShader(id, shader)
        }
        glLinkProgram(id)
        val ok = IntArray(1)
        glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
        check(ok[0] == GL_TRUE) { glGetProgramInfoLog(id) }
        return id
    }
}
