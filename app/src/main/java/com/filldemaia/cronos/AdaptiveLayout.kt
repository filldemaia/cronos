package com.filldemaia.cronos

/** Keep the established phone composition where it has room; use flow elsewhere. */
internal fun useFlowingClock(widthDp: Float, heightDp: Float, fontScale: Float): Boolean =
    widthDp >= 600f || widthDp < 360f || heightDp < 520f ||
        widthDp > heightDp || fontScale >= 1.3f

/** Width is the available content area, after page padding and width cap. */
internal fun stationGridColumns(widthDp: Float, fontScale: Float): Int {
    val minimumCardWidth = if (fontScale >= 1.3f) 155f * fontScale else 100f
    val spaceLimit = ((widthDp + 8f) / (minimumCardWidth + 8f)).toInt().coerceAtLeast(1)
    val desired = when {
        widthDp < 310f -> 2
        widthDp < 560f -> 3
        widthDp < 750f -> 4
        widthDp < 950f -> 5
        else -> 6
    }
    return minOf(desired, spaceLimit)
}
