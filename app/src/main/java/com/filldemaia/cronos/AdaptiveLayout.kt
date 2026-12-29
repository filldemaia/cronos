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

/** RAC+1 is retired from browsing and new selections; existing alarm IDs still resolve. */
internal fun isSelectableStation(id: String): Boolean = id != "rac1-mes1"

/** The packaged catalog is the canonical order; custom stations follow it. */
internal fun <T> stationDisplayOrder(stations: List<T>, id: (T) -> String): List<T> =
    stations.filter { isSelectableStation(id(it)) }

/** Only a currently playing ordinary station gets the full-width card. */
internal fun <T> featuredStation(stations: List<T>, currentId: String?, playing: Boolean, id: (T) -> String): T? =
    if (playing && currentId != null) stations.firstOrNull { id(it) == currentId } else null

/** Balance the ordinary mosaic rows across the available columns. This avoids
 * an isolated cell with empty placeholders. A single remaining card fills its row. */
internal fun stationGridRowSizes(itemCount: Int, columns: Int): List<Int> {
    require(itemCount >= 0 && columns > 0)
    if (itemCount == 0) return emptyList()
    val rowCount = (itemCount - 1) / columns + 1
    val each = itemCount / rowCount
    val extra = itemCount % rowCount
    return List(rowCount) { index -> each + if (index < extra) 1 else 0 }
}
