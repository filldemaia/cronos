package com.filldemaia.cronos.radio.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import com.filldemaia.cronos.featuredStation
import com.filldemaia.cronos.stationDisplayOrder
import com.filldemaia.cronos.stationGridColumns
import com.filldemaia.cronos.stationGridRowSizes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.filldemaia.cronos.radio.data.model.Station
import com.filldemaia.cronos.radio.ui.RadioViewModel
import com.filldemaia.cronos.radio.ui.components.RadioCard
import com.filldemaia.cronos.radio.ui.components.ScreenTitle
import com.filldemaia.cronos.radio.ui.components.StationLogoBanner
import com.filldemaia.cronos.radio.ui.components.StatusPill
import com.filldemaia.cronos.radio.ui.theme.RadioBlue
import com.filldemaia.cronos.radio.ui.theme.RadioGreen
import com.filldemaia.cronos.radio.ui.theme.RadioMuted
import com.filldemaia.cronos.radio.ui.theme.RadioOrange
import com.filldemaia.cronos.radio.ui.theme.RadioSurfaceHigh
import com.filldemaia.cronos.radio.ui.theme.RadioSurfaceHighest
import com.filldemaia.cronos.radio.ui.theme.RadioText
import com.filldemaia.cronos.radio.ui.theme.RadioYellow

@Composable
fun PlayerScreen(
    viewModel: RadioViewModel,
    onOpenPlayer: () -> Unit
) {
    val stations by viewModel.stations.collectAsStateWithLifecycle()
    val orderedStations = remember(stations) { stationDisplayOrder(stations) { it.id } }
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val playingOrdinary = playback.isPlaying && !playback.isScheduled && !playback.isTest && !playback.isLocalAlarm
    val currentId = playback.station?.id

    Column(
        modifier = Modifier
            .widthIn(max = if (settings.stationsGrid) 1080.dp else 760.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                ScreenTitle(
                    kicker = "En directe",
                    title = "Ràdio",
                subtitle = "Els Països Catalans en directe"
                )
            }
            LayoutToggle(
                grid = settings.stationsGrid,
                onSelect = { grid ->
                    if (grid != settings.stationsGrid) {
                        viewModel.updateSettings { it.copy(stationsGrid = grid) }
                    }
                }
            )
        }

        if (orderedStations.isEmpty()) {
            RadioCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Radio, contentDescription = null, tint = RadioMuted)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Carregant emissores…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = RadioMuted
                    )
                }
            }
        } else if (settings.stationsGrid) {
            StationGrid(
                stations = orderedStations,
                currentId = currentId,
                isPlaying = playback.isPlaying,
                featurePlaying = playingOrdinary,
                onClick = { station ->
                    if (playback.station?.id == station.id) {
                        onOpenPlayer()
                    } else {
                        viewModel.playStation(station)
                    }
                }
            )
        } else {
            val featured = featuredStation(orderedStations, currentId, playingOrdinary) { it.id }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (featured != null) {
                    StationGridCard(featured, isCurrent = true, isPlaying = true,
                        onClick = onOpenPlayer, featured = true)
                }
                orderedStations.filterNot { it.id == featured?.id }.forEach { station ->
                    StationCard(
                        station = station,
                        isCurrent = playback.station?.id == station.id,
                        isPlaying = playback.station?.id == station.id && playback.isPlaying,
                        onClick = {
                            if (playback.station?.id == station.id) {
                                onOpenPlayer()
                            } else {
                                viewModel.playStation(station)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun LayoutToggle(grid: Boolean, onSelect: (Boolean) -> Unit) {
    Surface(
        shape = RoundedCornerShape(13.dp),
        color = RadioSurfaceHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(Modifier.padding(2.dp).selectableGroup()) {
            LayoutToggleOption(
                icon = Icons.AutoMirrored.Filled.ViewList,
                description = "Mostra les emissores en llista",
                selected = !grid,
                onClick = { onSelect(false) }
            )
            LayoutToggleOption(
                icon = Icons.Filled.GridView,
                description = "Mostra les emissores en mosaic",
                selected = grid,
                onClick = { onSelect(true) }
            )
        }
    }
}

@Composable
private fun LayoutToggleOption(
    icon: ImageVector,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (selected) RadioSurfaceHighest else RadioSurfaceHigh
    ) {
        Box(
            modifier = Modifier.size(48.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = description,
                tint = if (selected) RadioOrange else RadioMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun StationCard(
    station: Station,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (isCurrent) RadioSurfaceHigh else MaterialTheme.colorScheme.surface,
        border = if (isCurrent) {
            BorderStroke(1.dp, RadioBlue.copy(alpha = 0.45f))
        } else {
            null
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StationLogoBanner(
                station = station,
                height = 50.dp,
                modifier = Modifier.width(82.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    station.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = RadioText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    station.tagline,
                    style = MaterialTheme.typography.bodySmall,
                    color = RadioMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                isCurrent && isPlaying -> StatusPill("SONANT", RadioGreen)
                isCurrent -> StatusPill("PAUSA", RadioYellow)
                station.isCustom -> StatusPill("MEVA", RadioBlue)
                else -> Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = "Escolta ${station.name}",
                    tint = RadioOrange,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
internal fun StationGrid(
    stations: List<Station>,
    currentId: String?,
    isPlaying: Boolean,
    featurePlaying: Boolean = isPlaying,
    onClick: (Station) -> Unit
) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val gridWidth = minOf(maxWidth, 1080.dp)
        val columns = stationGridColumns(gridWidth.value, fontScale)
        val featured = featuredStation(stations, currentId, featurePlaying) { it.id }
        val remaining = stations.filterNot { it.id == featured?.id }
        // Exactly the same width for each ordinary card, even in a short last row.
        val ordinaryWidth = (gridWidth - 8.dp * (columns - 1)) / columns
        Column(modifier = Modifier.width(gridWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // The currently playing station alone occupies the full-width row.
            // Center short rows without enlarging their ordinary cards.
            if (featured != null) {
                StationGridCard(
                    station = featured,
                    isCurrent = featured.id == currentId,
                    isPlaying = featured.id == currentId && isPlaying,
                    onClick = { onClick(featured) },
                    featured = true
                )
            }
            var offset = 0
            stationGridRowSizes(remaining.size, columns).forEach { count ->
                val rowStations = remaining.subList(offset, offset + count)
                offset += count
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    rowStations.forEach { station ->
                        Box(Modifier.width(ordinaryWidth)) {
                            StationGridCard(
                                station = station,
                                isCurrent = station.id == currentId,
                                isPlaying = station.id == currentId && isPlaying,
                                onClick = { onClick(station) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StationGridCard(
    station: Station,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    featured: Boolean = false
) {
    val statusColor = when {
        !isCurrent -> if (station.isCustom) RadioBlue else RadioMuted
        isPlaying -> RadioGreen
        else -> RadioYellow
    }
    val statusText = when {
        isCurrent -> if (isPlaying) "SONANT" else "PAUSA"
        station.isCustom -> "MEVA"
        else -> null
    }
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag("station-grid-card-${station.id}"),
        shape = RoundedCornerShape(18.dp),
        color = if (isCurrent) RadioSurfaceHigh else MaterialTheme.colorScheme.surface,
        border = if (isCurrent) {
            BorderStroke(1.dp, RadioBlue.copy(alpha = 0.45f))
        } else {
            null
        }
    ) {
        if (featured) {
            FeaturedStationContent(station, statusText, statusColor)
        } else Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StationLogoBanner(
                station = station,
                height = 54.dp,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(7.dp))
            Text(
                station.name,
                style = MaterialTheme.typography.titleSmall,
                color = RadioText,
                textAlign = TextAlign.Center,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            // Reserve one text line at every font scale, including no status.
            Text(
                statusText.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = statusColor,
                fontWeight = FontWeight.SemiBold,
                minLines = 1,
                maxLines = 1
            )
        }
    }
}

/** The playing station gets a larger logo and extra text, not a huge empty tile.
 * Stack at large font scales on phones to leave the full width for the name. */
@Composable
private fun FeaturedStationContent(station: Station, statusText: String?, statusColor: Color) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp)) {
        val scale = LocalDensity.current.fontScale
        val horizontal = maxWidth >= 280.dp && (scale < 1.3f || maxWidth >= 480.dp)
        if (horizontal) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StationLogoBanner(station, 84.dp, Modifier.width(104.dp))
                FeaturedStationLabels(
                    station = station,
                    statusText = statusText,
                    statusColor = statusColor,
                    modifier = Modifier.weight(1f),
                    centered = false
                )
                if (statusText == null) Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = RadioOrange,
                    modifier = Modifier.size(28.dp)
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StationLogoBanner(station, 84.dp, Modifier.widthIn(max = 160.dp).fillMaxWidth())
                FeaturedStationLabels(station, statusText, statusColor, Modifier.fillMaxWidth(), centered = true)
            }
        }
    }
}

@Composable
private fun FeaturedStationLabels(
    station: Station,
    statusText: String?,
    statusColor: Color,
    modifier: Modifier,
    centered: Boolean
) {
    Column(
        modifier = modifier,
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        val textAlignment = if (centered) TextAlign.Center else TextAlign.Start
        Text(
            station.name,
            style = MaterialTheme.typography.titleLarge,
            color = RadioText,
            fontWeight = FontWeight.SemiBold,
            textAlign = textAlignment
        )
        Text(
            station.tagline,
            style = MaterialTheme.typography.bodyMedium,
            color = RadioMuted,
            textAlign = textAlignment
        )
        if (statusText != null) {
            Text(
                statusText,
                style = MaterialTheme.typography.labelSmall,
                color = statusColor,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
