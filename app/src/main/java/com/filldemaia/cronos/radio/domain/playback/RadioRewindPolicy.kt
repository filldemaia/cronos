package com.filldemaia.cronos.radio.domain.playback

/**
 * Cronos never promises history that the currently loaded, authorized source
 * cannot already seek. The provider's public player is a separate capability.
 */
internal object RadioRewindPolicy {
    const val MAX_MINUTES = 60
    const val MAX_DURATION_US = 3_600_000_000L

    /**
     * Limit known, seekable history without inventing timestamps. Authorization
     * must come from the source integration, not the station ID or its website.
     * Invalid, unknown or unauthorized windows are empty.
     */
    fun window(startUs: Long, liveEdgeUs: Long, authorized: Boolean): TimeshiftWindow {
        val safeEdge = liveEdgeUs.coerceAtLeast(0L)
        if (!authorized || startUs < 0L || startUs > safeEdge || liveEdgeUs < 0L) {
            return TimeshiftWindow(safeEdge, safeEdge)
        }
        val capStart = (safeEdge - MAX_DURATION_US).coerceAtLeast(0L)
        return TimeshiftWindow(maxOf(startUs, capStart), safeEdge)
    }

    /**
     * Public listening pages, not stream endpoints or permission to copy.
     * Do not infer native integration from a provider's own rewind feature.
     */
    fun officialPage(stationId: String): String? = when (stationId) {
        "catalunya-radio" -> "https://www.3cat.cat/3cat/directes/catalunya-radio/"
        "catalunya-informacio" -> "https://www.3cat.cat/3cat/directes/3catinfo-radio/"
        "catalunya-musica" -> "https://www.3cat.cat/3cat/directes/catalunya-musica/"
        "icat" -> "https://www.3cat.cat/3cat/directes/icat/"
        "rac1" -> "https://www.rac1.cat/directe"
        else -> null
    }
}
