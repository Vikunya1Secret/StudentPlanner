package com.klein.studentplanner.ui

import androidx.compose.runtime.saveable.listSaver
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** HSV uses [0, 360] for hue so both red edges can retain a distinct marker position. */
internal data class PickerColor(val hue: Float, val saturation: Float, val brightness: Float) {
    init {
        require(hue in 0f..360f && saturation in 0f..1f && brightness in 0f..1f)
    }

    fun at(xFraction: Float, yFraction: Float): PickerColor = copy(
        hue = xFraction.coerceIn(0f, 1f) * 360f,
        saturation = yFraction.coerceIn(0f, 1f),
    )

    fun toRgb(): Int {
        fun channel(offset: Int): Int {
            val k = (offset + hue / 60f) % 6f
            val amount = brightness * (1f - saturation * max(0f, minOf(k, 4f - k, 1f)))
            return (amount * 255f).roundToInt()
        }
        return (channel(5) shl 16) or (channel(3) shl 8) or channel(1)
    }

    companion object {
        val Saver = listSaver<PickerColor, Float>(
            save = { listOf(it.hue, it.saturation, it.brightness) },
            restore = { PickerColor(it[0], it[1], it[2]) },
        )

        fun fromRgb(rgb: Int): PickerColor {
            val red = (rgb shr 16 and 255) / 255f
            val green = (rgb shr 8 and 255) / 255f
            val blue = (rgb and 255) / 255f
            val value = maxOf(red, green, blue)
            val delta = value - min(min(red, green), blue)
            val sector = when {
                delta == 0f -> 0f
                value == red -> (green - blue) / delta
                value == green -> 2f + (blue - red) / delta
                else -> 4f + (red - green) / delta
            }
            return PickerColor((sector * 60f + 360f) % 360f, if (value == 0f) 0f else delta / value, value)
        }
    }
}
