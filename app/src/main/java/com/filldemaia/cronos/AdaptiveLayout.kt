package com.filldemaia.cronos

/** Put navigation at the side only when it frees useful vertical space. */
internal fun useNavigationRail(widthDp: Float, heightDp: Float): Boolean =
    widthDp >= 840f || (widthDp >= 600f && widthDp > heightDp)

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
