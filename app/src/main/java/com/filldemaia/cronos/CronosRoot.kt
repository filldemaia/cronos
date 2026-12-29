package com.filldemaia.cronos

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.filldemaia.cronos.radio.playback.PlaybackMode
import com.filldemaia.cronos.radio.ui.RadioViewModel
import com.filldemaia.cronos.radio.ui.components.MiniPlayer
import com.filldemaia.cronos.radio.ui.screens.FullPlayerScreen
import com.filldemaia.cronos.radio.ui.screens.PlayerScreen
import com.filldemaia.cronos.radio.ui.screens.ReliabilityScreen
import com.filldemaia.cronos.radio.ui.screens.SchedulesScreen
import com.filldemaia.cronos.radio.ui.screens.SettingsScreen
import com.filldemaia.cronos.radio.ui.theme.RadioOrange
import com.filldemaia.cronos.radio.ui.theme.RadioSurface
import kotlinx.coroutines.launch

internal enum class MainTab(val label: String, val icon: Int) {
    RELLOTGE("Rellotge", R.drawable.nav_clock),
    RADIO("Ràdio", R.drawable.nav_radio),
    ALARMES("Alarmes", R.drawable.nav_alarm),
    AJUSTAMENTS("Configuració", R.drawable.nav_settings)
}

@Composable
fun CronosRoot(viewModel: RadioViewModel, clockSettings: SettingsRepository) {
    val onboarded by viewModel.onboarded.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val pagerState = rememberPagerState(pageCount = { MainTab.entries.size })
    val scope = rememberCoroutineScope()
    var fullPlayerOpen by rememberSaveable { mutableStateOf(false) }
    var reliabilityOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }
    // Obrim directament el rellotge: no cal cap visita guiada ni permisos fins
    // que l'usuari els necessiti. Marquem la migració amb el flux existent.
    LaunchedEffect(onboarded) {
        if (onboarded == false) viewModel.completeOnboarding()
    }

    if (reliabilityOpen) {
        BackHandler { reliabilityOpen = false }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
                ReliabilityScreen(
                    viewModel = viewModel,
                    onOpenSchedules = {
                        reliabilityOpen = false
                        scope.launch { pagerState.scrollToPage(MainTab.ALARMES.ordinal) }
                    },
                    onBack = { reliabilityOpen = false }
                )
            }
        }
    } else if (fullPlayerOpen) {
        val stations by viewModel.stations.collectAsStateWithLifecycle()
        FullPlayerScreen(
            playback = playback,
            settings = settings,
            onClose = { fullPlayerOpen = false },
            onTogglePlayPause = viewModel::togglePlayPause,
            onStop = viewModel::stop,
            onStopLocalAlarm = viewModel::stopLocalAlarm,
            onSeekRelative = viewModel::seekRelative,
            onGoLive = viewModel::goLive,
            onSeekToUs = viewModel::seekToUs,
            onSetSleepTimer = viewModel::setSleepTimer,
            artworkStation = stations.firstOrNull { it.id == playback.station?.id } ?: playback.station
        )
    } else {
        MainScaffold(
            viewModel = viewModel,
            clockSettings = clockSettings,
            snackbarHostState = snackbarHostState,
            pagerState = pagerState,
            onOpenPlayer = { fullPlayerOpen = true },
            onOpenReliability = { reliabilityOpen = true }
        )
    }
}

@Composable
private fun MainScaffold(
    viewModel: RadioViewModel,
    clockSettings: SettingsRepository,
    snackbarHostState: SnackbarHostState,
    pagerState: PagerState,
    onOpenPlayer: () -> Unit,
    onOpenReliability: () -> Unit
) {
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val miniPlayerVisible = playback.mode != PlaybackMode.IDLE || playback.station != null
    val scope = rememberCoroutineScope()
    // Nav and the pager use one state: a tap and a touch gesture never select
    // different screens. No custom edge recognizer overrides Android Back.
    val select: (Int) -> Unit = { index -> scope.launch { pagerState.animateScrollToPage(index) } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rail = useNavigationRail(maxWidth.value, maxHeight.value)
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState, modifier = Modifier.padding(horizontal = 12.dp))
            },
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    AnimatedVisibility(visible = miniPlayerVisible) {
                        Box(Modifier.widthIn(max = 1080.dp)) {
                            MiniPlayer(
                                playback = playback,
                                onOpen = onOpenPlayer,
                                onTogglePlayPause = viewModel::togglePlayPause
                            )
                        }
                    }
                    if (!rail) TabNavigation(pagerState.currentPage, select, rail = false)
                }
            }
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                if (rail) TabNavigation(pagerState.currentPage, select, rail = true)
                TabPager(pagerState, Modifier.weight(1f).fillMaxHeight()) { page ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        when (MainTab.entries[page]) {
                            MainTab.RELLOTGE -> ClockScreen(
                                settings = clockSettings, visible = pagerState.currentPage == page
                            )
                            MainTab.RADIO -> PlayerScreen(viewModel = viewModel, onOpenPlayer = onOpenPlayer)
                            MainTab.ALARMES -> Box(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
                                SchedulesScreen(viewModel = viewModel)
                            }
                            MainTab.AJUSTAMENTS -> Box(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
                                SettingsScreen(
                                    viewModel = viewModel,
                                    clockSettings = clockSettings,
                                    onOpenReliability = onOpenReliability
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Standard Compose horizontal paging cooperates with child touch controls and the system Back gesture. */
@Composable
internal fun TabPager(state: PagerState, modifier: Modifier = Modifier, content: @Composable (Int) -> Unit) {
    HorizontalPager(state = state, modifier = modifier, verticalAlignment = Alignment.Top) { page ->
        content(page)
    }
}

/** Selection semantics and accessible names are retained without visible captions. */
@Composable
internal fun TabNavigation(selected: Int, onSelect: (Int) -> Unit, rail: Boolean) {
    if (rail) {
        NavigationRail(containerColor = RadioSurface) {
            MainTab.entries.forEachIndexed { index, tab ->
                NavigationRailItem(
                    selected = selected == index,
                    onClick = { onSelect(index) },
                    icon = { Icon(painterResource(tab.icon), contentDescription = tab.label) },
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = RadioOrange,
                        indicatorColor = RadioOrange.copy(alpha = 0.16f),
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }
    } else {
        // The standard labeled NavigationBar reserves height even with no labels.
        // Keep the system inset, but use one centered 56dp row with full-size
        // selectable touch targets and the same visual selection indicator.
        Surface(color = RadioSurface) {
            Box(Modifier.fillMaxWidth().windowInsetsPadding(NavigationBarDefaults.windowInsets)) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                        .selectableGroup().testTag("cronos-bottom-navigation"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MainTab.entries.forEachIndexed { index, tab ->
                        val active = selected == index
                        Box(
                            modifier = Modifier.weight(1f).fillMaxHeight()
                                .selectable(selected = active, role = Role.Tab, onClick = { onSelect(index) }),
                            contentAlignment = Alignment.Center
                        ) {
                            if (active) {
                                Box(Modifier.size(56.dp, 36.dp)
                                    .background(RadioOrange.copy(alpha = 0.16f), CircleShape))
                            }
                            Icon(
                                painterResource(tab.icon),
                                contentDescription = tab.label,
                                tint = if (active) RadioOrange else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
