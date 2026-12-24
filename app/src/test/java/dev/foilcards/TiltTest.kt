package dev.foilcards

import org.junit.Assert.assertArrayEquals
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class TiltTest {
    private val flat = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    private val c = cos(0.2f)
    private val s = sin(0.2f)

    @Test fun `turning on the table turns the light and does not lean it`() {
        // The phone turns anticlockwise, so the room turns clockwise as seen on the screen.
        val turned = floatArrayOf(c, -s, 0f, s, c, 0f, 0f, 0f, 1f)
        assertArrayEquals(floatArrayOf(0f, 0f, -0.2f), movement(flat, turned), 0.001f)
    }

    @Test fun `raising an edge leans towards it, flat or upright`() {
        val rightUp = floatArrayOf(c, 0f, -s, 0f, 1f, 0f, s, 0f, c)
        assertArrayEquals(floatArrayOf(2.4f * s, 0f, 0f), movement(flat, rightUp), 0.001f)
        // Held upright, then the top falls back.
        val upright = floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f, 0f, 1f, 0f)
        val back = floatArrayOf(1f, 0f, 0f, 0f, s, -c, 0f, c, s)
        assertArrayEquals(floatArrayOf(0f, -2.4f * s, 0f), movement(upright, back), 0.001f)
    }
}
