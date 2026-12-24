package com.luma.gallery.image

import androidx.annotation.StringRes
import com.luma.gallery.R

/** The sliders of the Adjust tool, each from -100 to 100; 0 leaves the photo as it is. */
internal data class PhotoAdjust(
    val brightness: Int = 0, val contrast: Int = 0, val saturation: Int = 0, val warmth: Int = 0, val tint: Int = 0,
) {
    val isNeutral: Boolean get() = this == PhotoAdjust()
}

internal enum class Adjustment(@StringRes val labelRes: Int) {
    BRIGHTNESS(R.string.adjust_brightness), CONTRAST(R.string.adjust_contrast), SATURATION(R.string.adjust_saturation),
    WARMTH(R.string.adjust_warmth), TINT(R.string.adjust_tint);

    fun of(adjust: PhotoAdjust): Int = when (this) {
        BRIGHTNESS -> adjust.brightness
        CONTRAST -> adjust.contrast
        SATURATION -> adjust.saturation
        WARMTH -> adjust.warmth
        TINT -> adjust.tint
    }

    fun set(adjust: PhotoAdjust, value: Int): PhotoAdjust = when (this) {
        BRIGHTNESS -> adjust.copy(brightness = value)
        CONTRAST -> adjust.copy(contrast = value)
        SATURATION -> adjust.copy(saturation = value)
        WARMTH -> adjust.copy(warmth = value)
        TINT -> adjust.copy(tint = value)
    }
}

/** The ready-made looks of the Filters tool. [matrix] is a 4 × 5 colour matrix as Android's ColorMatrix takes it. */
internal enum class PhotoLook(@StringRes val labelRes: Int, val matrix: FloatArray) {
    NONE(R.string.look_none, saturated(1f)),
    VIVID(R.string.look_vivid, contrasted(saturated(1.4f), 1.12f)),
    WARM(R.string.look_warm, rows(1.08f, .04f, 0f, 6f, 0f, 1.01f, 0f, 2f, 0f, 0f, .84f, -2f)),
    COOL(R.string.look_cool, rows(.88f, 0f, 0f, -2f, 0f, 1f, .02f, 0f, 0f, .05f, 1.1f, 8f)),
    MATTE(R.string.look_matte, contrasted(saturated(.72f), .78f, 14f)),
    MONO(R.string.look_mono, saturated(0f)),
    STRONG_MONO(R.string.look_strong_mono, contrasted(saturated(0f), 1.55f, -8f)),
    SEPIA(R.string.look_sepia, rows(.39f, .72f, .17f, 4f, .35f, .65f, .15f, 0f, .27f, .5f, .12f, -6f)),
}

/** Everything Adjust and Filters do, as one colour matrix; null when the colours stay as they are. */
internal fun photoColorMatrix(adjust: PhotoAdjust, look: PhotoLook, strength: Int): FloatArray? {
    val share = if (look == PhotoLook.NONE) 0f else strength.coerceIn(0, 100) / 100f
    if (adjust.isNeutral && share == 0f) return null
    val contrast = adjust.contrast / 100f
    val scale = if (contrast >= 0f) 1f + contrast * .8f else 1f + contrast * .6f
    val lift = adjust.brightness * .7f * scale + 128f * (1f - scale)
    val warmth = adjust.warmth * .34f
    val tint = adjust.tint * .26f
    val tone = rows(scale, 0f, 0f, lift + warmth + tint / 2f, 0f, scale, 0f, lift - tint, 0f, 0f, scale, lift - warmth + tint / 2f)
    val toned = concat(saturated(1f + adjust.saturation / 100f), tone)
    if (share == 0f) return toned
    val plain = saturated(1f)
    return concat(FloatArray(20) { plain[it] + (look.matrix[it] - plain[it]) * share }, toned)
}

/** Applies [first], then [then]. */
private fun concat(then: FloatArray, first: FloatArray) = FloatArray(20) { index ->
    val row = index / 5
    val column = index % 5
    (0..3).sumOf { (then[row * 5 + it] * first[it * 5 + column]).toDouble() }.toFloat() + if (column == 4) then[row * 5 + 4] else 0f
}

/** Three rows of red, green, blue and a constant; alpha stays. */
private fun rows(vararg v: Float) = floatArrayOf(
    v[0], v[1], v[2], 0f, v[3], v[4], v[5], v[6], 0f, v[7], v[8], v[9], v[10], 0f, v[11], 0f, 0f, 0f, 1f, 0f)

private fun saturated(amount: Float): FloatArray {
    val red = .3f * (1f - amount)
    val green = .59f * (1f - amount)
    val blue = .11f * (1f - amount)
    return rows(red + amount, green, blue, 0f, red, green + amount, blue, 0f, red, green, blue + amount, 0f)
}

private fun contrasted(matrix: FloatArray, scale: Float, lift: Float = 0f) = FloatArray(20) { index ->
    when {
        index >= 15 -> matrix[index]
        index % 5 == 4 -> matrix[index] * scale + 128f * (1f - scale) + lift
        else -> matrix[index] * scale
    }
}
