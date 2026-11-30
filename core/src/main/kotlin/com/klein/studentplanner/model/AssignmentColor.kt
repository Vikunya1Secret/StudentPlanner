package com.klein.studentplanner.model

@JvmInline
value class AssignmentColor(val rgb: Int) {
    init {
        require(rgb in 0..0xFFFFFF) { "Color must be a 24-bit RGB value" }
    }

    fun toHex(): String = "#" + rgb.toString(16).padStart(6, '0').uppercase()

    fun toArgb(): Int = rgb or 0xFF000000.toInt()

    companion object {
        val WHITE = AssignmentColor(0xFFFFFF)
        private val hexColor = Regex("#[0-9a-fA-F]{6}")

        fun parse(raw: String): AssignmentColor? =
            if (hexColor.matches(raw)) AssignmentColor(raw.substring(1).toInt(16)) else null
    }
}
