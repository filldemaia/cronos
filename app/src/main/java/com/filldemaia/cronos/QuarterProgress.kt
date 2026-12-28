package com.filldemaia.cronos

/** Fraction of each elapsed 15-minute quarter; minute is local wall-clock minute, 0..59. */
internal fun quarterProgress(minute: Int, quarter: Int): Float {
    require(minute in 0..59)
    require(quarter in 0..3)
    return ((minute - quarter * 15) / 15f).coerceIn(0f, 1f)
}
