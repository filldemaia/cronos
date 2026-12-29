package com.filldemaia.cronos

/** Fraction of each elapsed 15-minute quarter; minute is local wall-clock minute, 0..59. */
internal fun quarterProgress(minute: Int, quarter: Int): Float {
    require(minute in 0..59)
    require(quarter in 0..3)
    return ((minute - quarter * 15) / 15f).coerceIn(0f, 1f)
}

/** One sampled wall-clock instant. The seconds sweep is independent of the written-second setting. */
internal data class QuarterLightFrame(
    val minute: Int,
    val headAngle: Float,
    val pulse: Float,
    val golden: Boolean
)

internal fun quarterLightFrame(minute: Int, millisInMinute: Int): QuarterLightFrame {
    require(minute in 0..59)
    require(millisInMinute in 0..59_999)
    // Rise gently over 550 ms, then return to normal over 2.65 s.
    val pulse = when {
        millisInMinute < 550 -> 0.5 - 0.5 * kotlin.math.cos(Math.PI * millisInMinute / 550)
        millisInMinute < 3_200 -> 0.5 + 0.5 * kotlin.math.cos(Math.PI * (millisInMinute - 550) / 2_650)
        else -> 0.0
    }
    return QuarterLightFrame(minute, -90f + millisInMinute * (360f / 60_000f), pulse.toFloat(), minute == 0)
}

internal data class LightStop(val position: Float, val strength: Float)

// Relative angles from the leading light: long, fading tail; short, soft forward edge.
private val sweepOffsets = floatArrayOf(-52f, -28f, -12f, -4f, 0f, 3f, 7f)
private val sweepStrengths = floatArrayOf(0f, .16f, .50f, .82f, .96f, .40f, 0f)
private fun normalizeAngle(angle: Float): Float = ((angle % 360f) + 360f) % 360f

internal fun lightStrengthAt(angle: Float, headAngle: Float): Float {
    val relative = normalizeAngle(angle - headAngle + 180f) - 180f
    for (index in 0 until sweepOffsets.lastIndex) {
        val low = sweepOffsets[index]
        val high = sweepOffsets[index + 1]
        if (relative in low..high) {
            val p = (relative - low) / (high - low)
            return sweepStrengths[index] + (sweepStrengths[index + 1] - sweepStrengths[index]) * p
        }
    }
    return 0f
}

/** A continuous shader across the 360° seam, in Compose's clockwise sweep coordinates. */
internal fun quarterLightStops(headAngle: Float): List<LightStop> {
    val seam = lightStrengthAt(0f, headAngle)
    val stops = sweepOffsets.indices.mapNotNull { i ->
        val position = normalizeAngle(headAngle + sweepOffsets[i]) / 360f
        if (position == 0f) null else LightStop(position, sweepStrengths[i])
    }.sortedBy { it.position }
    return listOf(LightStop(0f, seam)) + stops + LightStop(1f, seam)
}
