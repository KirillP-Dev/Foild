package dev.foilcards

import android.content.Context
import android.view.LayoutInflater
import android.widget.GridLayout
import android.widget.TextView
import com.google.android.material.slider.Slider
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** What the sliders can change about a foil. Each is a uniform in foil.frag, where 0 is the foil as it should look. */
enum class Tuning(val uniform: String) {
    STRENGTH("uStrength"), COLOR("uColor"), SIZE("uSize"), WIDTH("uWidth"), SPEED("uSpeed"), ANGLE("uAngle");

    /** The value for the shader, from a slider that goes from -1 to 1 and is normal in the middle. Amounts go from none to three times as much. */
    fun fromSlider(at: Float): Float = when (this) {
        STRENGTH, COLOR, SPEED -> if (at < 0) at else 2 * at
        SIZE, WIDTH -> 3f.pow(at) - 1
        ANGLE -> at * PI.toFloat() / 2
    }

    fun label(context: Context, value: Float): String =
        if (this == ANGLE) context.getString(R.string.degrees, (value * 180 / PI.toFloat()).roundToInt())
        else context.getString(R.string.times, 1 + value)
}

fun tuningsOf(foil: Foil): List<Pair<Tuning, Int>> {
    val strength = Tuning.STRENGTH to R.string.tune_strength
    val color = Tuning.COLOR to R.string.tune_color
    val speed = Tuning.SPEED to R.string.tune_speed
    val angle = Tuning.ANGLE to R.string.tune_direction
    val rainbow = Tuning.WIDTH to R.string.tune_rainbow_width
    val light = Tuning.WIDTH to R.string.tune_light_width
    val lines = Tuning.WIDTH to R.string.tune_line_width
    fun size(name: Int) = Tuning.SIZE to name
    return when (foil) {
        Foil.NONE -> emptyList()
        Foil.TRADITIONAL, Foil.NEON_INK, Foil.EMBOSSED, Foil.AMPERSAND, Foil.INVISIBLE_INK, Foil.FACET ->
            listOf(strength, color, rainbow, speed, angle)
        Foil.SURGE -> listOf(strength, color, size(R.string.tune_streak_size), rainbow, speed, angle)
        Foil.GALAXY, Foil.COSMIC -> listOf(strength, color, size(R.string.tune_star_size), light, speed, angle)
        Foil.ETCHED, Foil.GOLD, Foil.FIRST_PLACE -> listOf(strength, color, size(R.string.tune_grain_size), light, speed, angle)
        Foil.SILVER, Foil.METAL_CARD, Foil.GILDED, Foil.RAISED, Foil.METALLIC_INK, Foil.METALLIC_LINES ->
            listOf(strength, light, speed)
        Foil.TEXTURED -> listOf(strength, color, size(R.string.tune_rib_spacing), light, speed, angle)
        Foil.OIL_SLICK -> listOf(strength, color, lines, speed, angle)
        Foil.STEP_AND_COMPLEAT -> listOf(strength, color, size(R.string.tune_symbol_size), rainbow, speed, angle)
        Foil.HALO -> listOf(strength, color, size(R.string.tune_band_width), light, speed, angle)
        Foil.CONFETTI -> listOf(strength, color, size(R.string.tune_flake_size), light, speed)
        Foil.RIPPLE -> listOf(strength, color, size(R.string.tune_ring_size), lines, speed, angle)
        Foil.SINGULARITY -> listOf(strength, color, size(R.string.tune_ring_size), light, speed)
        Foil.FRACTURE -> listOf(strength, color, size(R.string.tune_shard_size), light, speed, angle)
        Foil.DOUBLE_RAINBOW, Foil.RAINBOW -> listOf(strength, color, size(R.string.tune_rainbow_width), light, speed, angle)
        Foil.MANA, Foil.DRAGONSCALE -> listOf(strength, color, size(R.string.tune_line_spacing), lines, speed, angle)
        Foil.SPOTS -> listOf(strength, color, size(R.string.tune_spot_size), rainbow, speed, angle)
        Foil.DAZZLE -> listOf(strength, color, size(R.string.tune_dot_size), speed)
        Foil.VAULT -> listOf(strength, color, size(R.string.tune_band_width), light, speed, angle)
    }
}

/** The sliders for the foil on the screen. [onChange] gets the value for the shader. */
class TuningPanel(private val rows: GridLayout, private val onChange: (Tuning, Float) -> Unit) {
    private val sliders = mutableListOf<Slider>()
    val isEmpty get() = sliders.isEmpty()

    fun show(foil: Foil) {
        reset()
        rows.removeAllViews()
        sliders.clear()
        for ((tuning, name) in tuningsOf(foil)) {
            val cell = LayoutInflater.from(rows.context).inflate(R.layout.tuning, rows, false)
            val value = cell.findViewById<TextView>(R.id.value)
            val slider = cell.findViewById<Slider>(R.id.slider)
            cell.findViewById<TextView>(R.id.name).setText(name)
            slider.contentDescription = rows.context.getString(name)
            slider.setLabelFormatter { at -> tuning.label(rows.context, tuning.fromSlider(settled(at))) }
            value.text = tuning.label(rows.context, 0f)
            slider.addOnChangeListener { _, at, _ ->
                val number = tuning.fromSlider(settled(at))
                value.text = tuning.label(rows.context, number)
                onChange(tuning, number)
            }
            sliders += slider
            rows.addView(cell)
        }
    }

    fun reset() = sliders.forEach { it.value = 0f }

    /** Near the middle it is exactly normal, so that is easy to find again. */
    private fun settled(at: Float) = if (abs(at) < 0.04f) 0f else at
}
