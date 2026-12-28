package com.filldemaia.cronos.radio.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.filldemaia.cronos.radio.data.model.AppSettings
import com.filldemaia.cronos.radio.domain.playback.RadioRewindPolicy
import com.filldemaia.cronos.radio.domain.playback.ListeningIntent
import com.filldemaia.cronos.radio.domain.playback.SeekTarget
import com.filldemaia.cronos.radio.domain.playback.PendingSeek
import com.filldemaia.cronos.radio.playback.PlaybackMode
import com.filldemaia.cronos.radio.playback.PlaybackSnapshot
import com.filldemaia.cronos.radio.ui.components.CronosSeekBar
import com.filldemaia.cronos.radio.ui.components.MiniLabel
import com.filldemaia.cronos.radio.ui.components.StationLogo
import com.filldemaia.cronos.radio.ui.components.StatusPill
import com.filldemaia.cronos.radio.ui.components.formatClock
import com.filldemaia.cronos.radio.ui.theme.RadioBlue
import com.filldemaia.cronos.radio.ui.theme.RadioMuted
import com.filldemaia.cronos.radio.ui.theme.RadioNight
import com.filldemaia.cronos.radio.ui.theme.RadioOnAccent
import com.filldemaia.cronos.radio.ui.theme.RadioOrange
import com.filldemaia.cronos.radio.ui.theme.RadioRed
import com.filldemaia.cronos.radio.ui.theme.RadioSurface
import com.filldemaia.cronos.radio.ui.theme.RadioSurfaceHigh
import com.filldemaia.cronos.radio.ui.theme.RadioText
import com.filldemaia.cronos.radio.ui.theme.RadioYellow
import kotlinx.coroutines.delay

@Composable
fun FullPlayerScreen(
    playback: PlaybackSnapshot,
    settings: AppSettings,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onStop: () -> Unit,
    onStopLocalAlarm: () -> Unit,
    onSeekRelative: (Int) -> Unit,
    onGoLive: () -> Unit,
    onSeekToUs: (Long) -> Unit,
    onSetSleepTimer: (Int?) -> Unit
) {
    BackHandler(onBack = onClose)
    var menuOpen by remember { mutableStateOf(false) }
    var sleepDialogOpen by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val officialPage = playback.station?.takeUnless { it.isCustom }
        ?.let { RadioRewindPolicy.officialPage(it.id) }

    Surface(
        color = RadioNight,
        modifier = Modifier.fillMaxSize()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(RadioSurfaceHigh, RadioNight, RadioNight)
                    )
                )
                .systemBarsPadding()
                .padding(horizontal = 22.dp, vertical = 10.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            val artworkSize = (maxHeight * 0.35f).coerceIn(100.dp, 188.dp)
            val gap = (maxHeight * 0.035f).coerceIn(10.dp, 30.dp)
            val largeText = LocalDensity.current.fontScale >= 1.3f
            // Preserve the established portrait spacing when there is room.
            // heightIn supplies a finite minimum to the scrollable Column, so
            // weighted space can distribute that viewport without clipping
            // content if it grows beyond it.
            val roomyPortrait = maxHeight >= 620.dp && maxHeight >= maxWidth && !largeText
            val controlsGap = if (maxWidth < 280.dp) 8.dp else 26.dp
            Column(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
            ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = "Tanca el reproductor",
                        tint = RadioText,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "ARA SONA",
                    style = MaterialTheme.typography.labelSmall,
                    color = RadioMuted,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = "Opcions",
                            tint = RadioText
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Temporitzador") },
                            leadingIcon = {
                                Icon(Icons.Filled.Alarm, contentDescription = null)
                            },
                            onClick = {
                                menuOpen = false
                                sleepDialogOpen = true
                            }
                        )
                        if (playback.mode != PlaybackMode.IDLE && !playback.isAtLive && !playback.isLocalAlarm && !playback.isScheduled) {
                            DropdownMenuItem(
                                text = { Text("Torna al directe") },
                                onClick = {
                                    menuOpen = false
                                    onGoLive()
                                }
                            )
                        }
                        if (!playback.isScheduled && officialPage != null) {
                            DropdownMenuItem(
                                text = { Text("Reproductor oficial · historial") },
                                onClick = {
                                    menuOpen = false
                                    runCatching { uriHandler.openUri(officialPage) }
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Atura la reproducció") },
                            leadingIcon = {
                                Icon(Icons.Filled.Stop, contentDescription = null)
                            },
                            onClick = {
                                menuOpen = false
                                onStop()
                                onClose()
                            }
                        )
                    }
                }
            }

            Spacer(if (roomyPortrait) Modifier.weight(0.5f) else Modifier.height(gap))

            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(artworkSize),
                contentAlignment = Alignment.Center
            ) {
                val station = playback.station
                if (station != null) {
                    StationLogo(station, artworkSize)
                } else {
                    Box(
                        modifier = Modifier
                            .size(artworkSize)
                            .background(RadioSurface, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "È",
                            style = MaterialTheme.typography.displayLarge,
                            color = RadioMuted
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            Text(
                playback.station?.name ?: "cronos",
                style = MaterialTheme.typography.headlineMedium,
                color = RadioText,
                textAlign = TextAlign.Center,
                maxLines = if (largeText) 4 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(3.dp))
            Text(
                playback.station?.tagline ?: "Tria una emissora per començar",
                style = MaterialTheme.typography.bodyMedium,
                color = RadioMuted,
                textAlign = TextAlign.Center,
                maxLines = if (largeText) 3 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (playback.isScheduled) {
                    StatusPill(
                        if (playback.isTest) "PROVA" else "ALARMA",
                        if (playback.isTest) RadioBlue else RadioOrange
                    )
                    Spacer(Modifier.width(8.dp))
                }
                if (playback.mode != PlaybackMode.IDLE && !playback.isLocalAlarm) {
                    StatusPill(
                        when {
                            playback.isAtLive -> "DIRECTE"
                            playback.listeningIntent == ListeningIntent.PAUSED -> "PAUSAT · ${playback.delayLabel.removePrefix("-")}"
                            else -> "RETARD ${playback.delayLabel.removePrefix("-")}"
                        },
                        if (playback.isAtLive) MaterialTheme.colorScheme.tertiary else RadioYellow
                    )
                }
            }

            Spacer(if (roomyPortrait) Modifier.weight(0.5f) else Modifier.height(gap))

            if (playback.errorMessage != null && !playback.isLocalAlarm) {
                Text(
                    playback.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = RadioRed,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
            }

            if (playback.hasTimeshift) {
                val window = playback.window
                var dragTarget by remember(playback.station?.id, playback.startedAtMillis) { mutableStateOf<SeekTarget?>(null) }
                var pendingSeek by remember(playback.station?.id, playback.startedAtMillis) { mutableStateOf<PendingSeek?>(null) }
                val preview = dragTarget ?: pendingSeek?.takeIf { it.awaits(playback.seekRevision) }?.target
                val displayPositionUs = preview?.displayPosition(window) ?: playback.displayPositionUs
                val displayRatio = window.progress(displayPositionUs)
                val displayLive = preview?.returnLive ?: playback.isAtLive

                // Wait for a real service acknowledgement. Ratios shift with the
                // growing window and a tolerance of 1% can be 36 seconds.
                LaunchedEffect(pendingSeek, playback.seekRevision) {
                    val pending = pendingSeek ?: return@LaunchedEffect
                    if (!pending.awaits(playback.seekRevision)) {
                        pendingSeek = null
                    } else {
                        delay(2_500)
                        if (pendingSeek == pending) pendingSeek = null
                    }
                }
                val animatedRatio by animateFloatAsState(
                    targetValue = displayRatio,
                    animationSpec = when {
                        displayLive || preview != null -> snap()
                        else -> tween(durationMillis = 900, easing = LinearEasing)
                    },
                    label = "seekProgress"
                )

                // Espai reservat sempre: la barra no es mou quan apareix el botó.
                GoLiveSlot(visible = !displayLive, onClick = {
                    pendingSeek = PendingSeek(SeekTarget(window.liveEdgeUs, returnLive = true), playback.seekRevision)
                    dragTarget = null
                    onGoLive()
                })

                CronosSeekBar(
                    value = animatedRatio,
                    onValueChange = { dragTarget = SeekTarget.fromProgress(window, it) },
                    onValueChangeFinished = {
                        dragTarget?.let { target ->
                            pendingSeek = PendingSeek(target, playback.seekRevision)
                            if (target.returnLive) onGoLive() else onSeekToUs(target.positionUs)
                        }
                        dragTarget = null
                    },
                    isLive = displayLive,
                    modifier = Modifier.fillMaxWidth(),
                    onValueChangeCancelled = { dragTarget = null }
                )
                Row(Modifier.fillMaxWidth()) {
                    // Preserve the actual listening-time estimate with seconds.
                    // Snapping the live thumb does not alter physical audio time.
                    val clockPosition = preview?.displayPosition(window) ?: playback.positionUs
                    MiniLabel(
                        formatClock(System.currentTimeMillis() - window.delayUs(clockPosition) / 1_000L),
                        tabular = true
                    )
                    Spacer(Modifier.weight(1f))
                    MiniLabel(
                        if (displayLive) {
                            "Directe"
                        } else {
                            "Retard ${window.delayLabel(displayPositionUs).removePrefix("-")}"
                        },
                        tabular = true
                    )
                }
                Text(
                    "Historial des que has començat a escoltar (màxim 1 h)",
                    style = MaterialTheme.typography.labelSmall,
                    color = RadioMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
            } else if (!playback.isLocalAlarm && !playback.isScheduled) {
                Text(
                    "No hi ha historial disponible en aquesta connexió.",
                    style = MaterialTheme.typography.bodySmall,
                    color = RadioMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                if (officialPage != null) {
                    TextButton(
                        onClick = { runCatching { uriHandler.openUri(officialPage) } },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) { Text("Obre el reproductor oficial") }
                }
            }

            if (playback.isLocalAlarm) {
                Button(
                    onClick = onStopLocalAlarm,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = RadioRed)
                ) {
                    Icon(Icons.Filled.Alarm, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Atura el to d'alarma", fontWeight = FontWeight.Bold)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SkipButton(
                        seconds = settings.skipBackSeconds,
                        forward = false,
                        enabled = playback.hasTimeshift,
                        onClick = { onSeekRelative(-settings.skipBackSeconds) }
                    )
                    Spacer(Modifier.width(controlsGap))
                    FilledIconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.size(78.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = RadioOrange,
                            contentColor = RadioOnAccent
                        )
                    ) {
                        Icon(
                            if (playback.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (playback.isPlaying) "Pausa" else "Reprodueix",
                            modifier = Modifier.size(40.dp)
                        )
                    }
                    Spacer(Modifier.width(controlsGap))
                    SkipButton(
                        seconds = settings.skipForwardSeconds,
                        forward = true,
                        enabled = playback.hasTimeshift,
                        onClick = { onSeekRelative(settings.skipForwardSeconds) }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            playback.sleepTimerAtMillis?.let { at ->
                Text(
                    "S'atura a les ${formatClock(at)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = RadioYellow,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(if (roomyPortrait) Modifier.weight(0.35f) else Modifier.height(gap))
            }
        }
    }

    if (sleepDialogOpen) {
        AlertDialog(
            onDismissRequest = { sleepDialogOpen = false },
            title = { Text("Atura la ràdio d'aquí a…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(15, 30, 60, 90).forEach { minutes ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    onSetSleepTimer(minutes)
                                    sleepDialogOpen = false
                                },
                                label = { Text("$minutes min") }
                            )
                        }
                    }
                    playback.sleepTimerAtMillis?.let { at ->
                        Text(
                            "Actiu fins a les ${formatClock(at)}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = RadioYellow
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSetSleepTimer(null)
                        sleepDialogOpen = false
                    }
                ) {
                    Text("Desactiva")
                }
            },
            dismissButton = {
                TextButton(onClick = { sleepDialogOpen = false }) { Text("Tanca") }
            }
        )
    }
}

@Composable
private fun GoLiveSlot(visible: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
            GoLiveButton(onClick = onClick)
        }
    }
}

/**
 * Enllaç discret i centrat per tornar al directe: sense fons ni contorn, només
 * un punt daurat estable i el text. Es manté pla per no competir amb la
 * barra de progrés.
 */
@Composable
private fun GoLiveButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(6.dp)
                .background(RadioYellow, CircleShape)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "Torna al directe",
            style = MaterialTheme.typography.labelLarge,
            color = RadioYellow
        )
        // Compensa el punt i el seu espai perquè el text quedi òpticament centrat.
        Spacer(Modifier.width(14.dp))
    }
}

@Composable
private fun SkipButton(
    seconds: Int,
    forward: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(56.dp)) {
            Icon(
                if (forward) Icons.Filled.FastForward else Icons.Filled.FastRewind,
                contentDescription = if (forward) "Avança $seconds segons" else "Retrocedeix $seconds segons",
                tint = if (enabled) RadioText else RadioMuted,
                modifier = Modifier.size(34.dp)
            )
        }
        Text(
            "$seconds s",
            style = MaterialTheme.typography.labelSmall,
            color = RadioMuted
        )
    }
}
