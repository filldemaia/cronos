@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.filldemaia.cronos.radio.ui.screens

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.filldemaia.cronos.isSelectableStation
import com.filldemaia.cronos.radio.data.model.AppSettings
import com.filldemaia.cronos.radio.data.model.Schedule
import com.filldemaia.cronos.radio.data.model.Station
import com.filldemaia.cronos.radio.ui.components.CronosSlider
import com.filldemaia.cronos.radio.ui.components.StationLogo
import com.filldemaia.cronos.radio.ui.theme.RadioMuted
import com.filldemaia.cronos.radio.ui.theme.RadioNight
import com.filldemaia.cronos.radio.ui.theme.RadioOnAccent
import com.filldemaia.cronos.radio.ui.theme.RadioOrange
import com.filldemaia.cronos.radio.ui.theme.RadioOrangeDeep
import com.filldemaia.cronos.radio.ui.theme.RadioRed
import com.filldemaia.cronos.radio.ui.theme.RadioSurface
import com.filldemaia.cronos.radio.ui.theme.RadioSurfaceHigh
import com.filldemaia.cronos.radio.ui.theme.RadioText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

private val MONTH_NAMES_CA = listOf(
    "gener", "febrer", "març", "abril", "maig", "juny",
    "juliol", "agost", "setembre", "octubre", "novembre", "desembre"
)
private val SHORT_DAYS_CA = listOf("Dl", "Dt", "Dc", "Dj", "Dv", "Ds", "Dg")
private val LONG_DAYS_CA = listOf("Dilluns", "Dimarts", "Dimecres", "Dijous", "Divendres", "Dissabte", "Diumenge")
private val WEEKDAYS = listOf(1, 2, 3, 4, 5)
private val WEEKEND = listOf(6, 7)
private val EVERY_DAY = (1..7).toList()

private fun dateLabel(date: LocalDate): String {
    val month = MONTH_NAMES_CA[date.monthValue - 1]
    val preposition = if (month.first() in "aeiou") "d'" else "de "
    return "${date.dayOfMonth} $preposition$month de ${date.year}"
}

/** Full-window draft editor. Scheduling and persistence stay in the caller. */
@Composable
fun ScheduleEditorSheet(
    initial: Schedule?,
    stations: List<Station>,
    defaultFadeSeconds: Int,
    onDismiss: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
    onSave: (Schedule) -> Unit
) {
    var hour by rememberSaveable(initial?.id) { mutableStateOf(initial?.hour ?: 7) }
    var minute by rememberSaveable(initial?.id) { mutableStateOf(initial?.minute ?: 0) }
    var oneShot by rememberSaveable(initial?.id) { mutableStateOf(initial?.isOneShot ?: false) }
    // ArrayList is saveable by Android; never mutate it in place.
    var repeatDays by rememberSaveable(initial?.id) {
        mutableStateOf(ArrayList(initial?.repeatDays ?: WEEKDAYS))
    }
    var dateEpochDay by rememberSaveable(initial?.id) {
        mutableLongStateOf(
            (initial?.oneShotAtMillis
                ?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
                ?: LocalDate.now().plusDays(1)).toEpochDay()
        )
    }
    val selectedDate = LocalDate.ofEpochDay(dateEpochDay)
    // Retired stations remain resolvable for existing alarms only. A retired
    // reserve is never offered as a new primary, or vice versa.
    val primaryStations = stations.filter { isSelectableStation(it.id) || it.id == initial?.stationId }
    val reserveStations = stations.filter {
        isSelectableStation(it.id) || it.id in initial?.fallbackStationIds.orEmpty()
    }
    var stationId by rememberSaveable(initial?.id) {
        mutableStateOf(initial?.stationId ?: primaryStations.firstOrNull()?.id.orEmpty())
    }
    var soundUri by rememberSaveable(initial?.id) { mutableStateOf(initial?.soundUri) }
    var volumePercent by rememberSaveable(initial?.id) { mutableStateOf(initial?.volumePercent ?: 80) }
    var fadeSeconds by rememberSaveable(initial?.id) { mutableStateOf(initial?.fadeInSeconds ?: defaultFadeSeconds) }
    var stopAfterMinutes by rememberSaveable(initial?.id) { mutableStateOf(initial?.stopAfterMinutes) }
    var snoozeMinutes by rememberSaveable(initial?.id) {
        mutableStateOf(initial?.effectiveSnoozeMinutes ?: Schedule.DEFAULT_SNOOZE_MINUTES)
    }
    var fallbackIds by rememberSaveable(initial?.id) {
        mutableStateOf(ArrayList(initial?.fallbackStationIds ?: emptyList()))
    }
    var enabled by rememberSaveable(initial?.id) { mutableStateOf(initial?.enabled ?: true) }
    var picker by remember(initial?.id) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val picked = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            soundUri = picked?.toString() ?: "default"
        }
    }

    // Only fill a default for a fresh alarm. Do not silently substitute
    // another station when editing a saved alarm whose station is unavailable.
    if (initial == null && primaryStations.isNotEmpty() && primaryStations.none { it.id == stationId }) {
        LaunchedEffect(primaryStations, stationId) {
            if (primaryStations.none { it.id == stationId }) stationId = primaryStations.first().id
        }
    }
    val selectedStation = primaryStations.firstOrNull { it.id == stationId }
    val oneShotInstant = selectedDate
        .atTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        .atZone(ZoneId.systemDefault())
        .toInstant()
    val validation = when {
        soundUri == null && primaryStations.isEmpty() -> "No hi ha cap emissora disponible."
        soundUri == null && selectedStation == null -> "Tria una emissora."
        !oneShot && repeatDays.isEmpty() -> "Tria almenys un dia de la setmana."
        oneShot && !oneShotInstant.isAfter(Instant.now()) -> "La data i hora ja han passat."
        else -> null
    }
    val title = if (initial == null) "Nova alarma" else "Edita l'alarma"
    val submitLabel = if (initial == null) "Crea l'alarma" else "Desa els canvis"
    val save: () -> Unit = {
        if (validation == null) {
            // Keep the original data contract, including ID and bookkeeping
            // fields on an existing alarm; only the editable fields are copied.
            val base = initial ?: Schedule(hour = hour, minute = minute, stationId = stationId)
            onSave(
                base.copy(
                    hour = hour,
                    minute = minute,
                    repeatDays = if (oneShot) emptyList() else repeatDays.sorted(),
                    oneShotAtMillis = if (oneShot) oneShotInstant.toEpochMilli() else null,
                    stationId = stationId,
                    soundUri = soundUri,
                    enabled = enabled,
                    volumePercent = volumePercent,
                    fadeInSeconds = fadeSeconds,
                    stopAfterMinutes = stopAfterMinutes,
                    snoozeMinutes = snoozeMinutes,
                    fallbackStationIds = fallbackIds.filter { it != stationId }
                )
            )
        }
    }
    val ringtoneTitle = remember(soundUri) {
        when (val uri = soundUri) {
            null -> ""
            "default" -> "To d'alarma predeterminat"
            else -> runCatching { RingtoneManager.getRingtone(context, Uri.parse(uri))?.getTitle(context) }
                .getOrNull() ?: "To seleccionat"
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = RadioNight, contentColor = RadioText) {
            BoxWithConstraints(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
                contentAlignment = Alignment.TopCenter
            ) {
                val scale = LocalDensity.current.fontScale
                val wide = maxWidth >= 760.dp && scale < 1.7f
                val scrollAll = maxHeight < 300.dp || (scale >= 1.7f && maxHeight < 420.dp)
                val primary: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        TimePanel(hour, minute, onPicker = { picker = "time" })
                        RepeatPanel(
                            oneShot = oneShot,
                            repeatDays = repeatDays,
                            selectedDate = selectedDate,
                            onMode = { value ->
                                oneShot = value
                                if (!value && repeatDays.isEmpty()) repeatDays = ArrayList(WEEKDAYS)
                            },
                            onDays = { repeatDays = ArrayList(it) },
                            onDatePicker = { picker = "date" }
                        )
                        SourcePanel(
                            stations = primaryStations,
                            reserveStations = reserveStations,
                            selectedStation = selectedStation,
                            usesRadio = soundUri == null,
                            ringtoneTitle = ringtoneTitle,
                            fallbackIds = fallbackIds,
                            onSource = { useRadio ->
                                if (useRadio) soundUri = null else if (soundUri == null) soundUri = "default"
                            },
                            onStation = { station ->
                                stationId = station.id
                                fallbackIds = ArrayList(fallbackIds.filterNot { it == station.id })
                            },
                            onFallback = { id ->
                                fallbackIds = ArrayList(if (id in fallbackIds) fallbackIds - id else fallbackIds + id)
                            },
                            onRingtone = {
                                runCatching {
                                    ringtonePicker.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                        putExtra(
                                            RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                            if (soundUri == "default") RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                                            else Uri.parse(soundUri)
                                        )
                                    })
                                }
                            }
                        )
                    }
                }
                val secondary: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        VolumePanel(
                            volumePercent = volumePercent,
                            fadeSeconds = fadeSeconds,
                            stopAfterMinutes = stopAfterMinutes,
                            snoozeMinutes = snoozeMinutes,
                            onVolume = { volumePercent = it },
                            onFade = { fadeSeconds = it },
                            onSnooze = { snoozeMinutes = it },
                            onStop = { stopAfterMinutes = it }
                        )
                        EnabledPanel(enabled, onEnabled = { enabled = it })
                        if (initial != null) EditActions(onTest, onDelete)
                    }
                }
                val body: @Composable () -> Unit = {
                    if (wide) {
                        Row(
                            Modifier.fillMaxWidth().testTag("alarm-editor-columns"),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(Modifier.weight(1f)) { primary() }
                            Box(Modifier.weight(1f)) { secondary() }
                        }
                    } else {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            primary()
                            secondary()
                        }
                    }
                }
                Column(
                    Modifier.widthIn(max = if (wide) 1080.dp else 600.dp).fillMaxSize()
                        .testTag("alarm-editor")
                        .then(if (scrollAll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                        .padding(horizontal = 16.dp)
                ) {
                    EditorHeader(title, onDismiss)
                    if (scrollAll) {
                        body()
                    } else {
                        Column(
                            modifier = Modifier.weight(1f).fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 12.dp)
                                .testTag("alarm-editor-scroll")
                        ) { body() }
                    }
                    EditorFooter(submitLabel, validation, wide, onDismiss, save)
                }
            }

            // The platform pickers own keyboard/switch access, locale and Back.
            // Their windows follow this editor's composition instead of leaking
            // across a dismissal or activity recreation.
            picker?.let { kind ->
                DisposableEffect(kind) {
                    val dialog = if (kind == "time") {
                        TimePickerDialog(
                            context, { _, h, m -> hour = h; minute = m },
                            hour.coerceIn(0, 23), minute.coerceIn(0, 59), true
                        )
                    } else {
                        DatePickerDialog(
                            context,
                            { _, y, m, d -> dateEpochDay = LocalDate.of(y, m + 1, d).toEpochDay() },
                            selectedDate.year, selectedDate.monthValue - 1, selectedDate.dayOfMonth
                        ).apply {
                            val currentYear = LocalDate.now().year
                            val zone = ZoneId.systemDefault()
                            // Match the old year menu, including an older date
                            // already stored on an existing alarm.
                            datePicker.minDate = minOf(selectedDate, LocalDate.of(currentYear, 1, 1))
                                .atStartOfDay(zone).toInstant().toEpochMilli()
                            datePicker.maxDate = maxOf(selectedDate, LocalDate.of(currentYear + 5, 12, 31))
                                .atStartOfDay(zone).toInstant().toEpochMilli()
                        }
                    }
                    dialog.setOnDismissListener { picker = null }
                    dialog.show()
                    onDispose {
                        dialog.setOnDismissListener(null)
                        dialog.dismiss()
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorHeader(title: String, onDismiss: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title, style = MaterialTheme.typography.headlineSmall, color = RadioText,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        Surface(
            onClick = onDismiss, color = RadioSurface, shape = RoundedCornerShape(15.dp),
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Close, contentDescription = "Cancel·la", tint = RadioMuted)
            }
        }
    }
}

@Composable
private fun EditorFooter(
    title: String, validation: String?, wide: Boolean, onDismiss: () -> Unit, onSave: () -> Unit
) {
    Column(Modifier.fillMaxWidth().background(RadioNight).padding(top = 8.dp, bottom = 8.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        validation?.let {
            Text(
                it, style = MaterialTheme.typography.bodyMedium, color = RadioRed,
                modifier = Modifier.padding(vertical = 8.dp).semantics { stateDescription = "Error" }
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (wide) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Cancel·la", color = RadioMuted)
                }
                Spacer(Modifier.weight(1f))
            }
            Button(
                onClick = onSave, enabled = validation == null,
                modifier = (if (wide) Modifier.widthIn(min = 240.dp) else Modifier.fillMaxWidth())
                    .heightIn(min = 52.dp).testTag("alarm-editor-save"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = RadioOrange, contentColor = RadioOnAccent)
            ) { Text(title, style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
private fun Panel(
    modifier: Modifier = Modifier,
    high: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = if (high) RadioSurfaceHigh else RadioSurface,
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
private fun PanelTitle(title: String) {
    Text(
        title, style = MaterialTheme.typography.titleMedium, color = RadioText,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun TimePanel(hour: Int, minute: Int, onPicker: () -> Unit) {
    Panel(high = true) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Hora", style = MaterialTheme.typography.titleSmall, color = RadioMuted, modifier = Modifier.weight(1f))
            Text("24 h", style = MaterialTheme.typography.bodySmall, color = RadioMuted)
        }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                Modifier.widthIn(max = 320.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TimeTile("%02d".format(hour), "Hora", Modifier.weight(1f), onPicker)
                Text(":", style = MaterialTheme.typography.displaySmall, color = RadioMuted)
                TimeTile("%02d".format(minute), "Minut", Modifier.weight(1f), onPicker)
            }
        }
    }
}

@Composable
private fun TimeTile(value: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    val scale = LocalDensity.current.fontScale
    Surface(
        onClick = onClick, modifier = modifier.heightIn(min = 72.dp).semantics {
            contentDescription = "$label: $value"
        }, color = RadioSurface, shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                value, style = if (scale >= 1.6f) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displayMedium,
                color = RadioText,
                textAlign = TextAlign.Center, modifier = Modifier.clearAndSetSemantics { }
            )
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = RadioOrange, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun Segments(
    first: String, second: String, firstSelected: Boolean,
    onSelected: (Boolean) -> Unit, firstIcon: ImageVector? = null, secondIcon: ImageVector? = null
) {
    Surface(color = RadioNight, shape = RoundedCornerShape(14.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(3.dp)) {
            val stacked = maxWidth < 240.dp || LocalDensity.current.fontScale >= 1.6f
            if (stacked) {
                Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Segment(first, firstSelected, Modifier.fillMaxWidth(), firstIcon) { onSelected(true) }
                    Segment(second, !firstSelected, Modifier.fillMaxWidth(), secondIcon) { onSelected(false) }
                }
            } else {
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Segment(first, firstSelected, Modifier.weight(1f), firstIcon) { onSelected(true) }
                    Segment(second, !firstSelected, Modifier.weight(1f), secondIcon) { onSelected(false) }
                }
            }
        }
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, modifier: Modifier, icon: ImageVector?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(11.dp)
    Surface(
        modifier = modifier.clip(shape).selectable(selected, role = Role.RadioButton, onClick = onClick),
        color = if (selected) RadioOrangeDeep.copy(alpha = 0.26f) else RadioNight,
        shape = shape,
        border = if (selected) BorderStroke(1.dp, RadioOrangeDeep) else null
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val tint = if (selected) RadioOrange else RadioMuted
            if (icon != null || selected) {
                Icon(icon ?: Icons.Default.Check, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(5.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, color = tint)
        }
    }
}

@Composable
private fun RepeatPanel(
    oneShot: Boolean, repeatDays: List<Int>, selectedDate: LocalDate,
    onMode: (Boolean) -> Unit, onDays: (List<Int>) -> Unit, onDatePicker: () -> Unit
) {
    Panel {
        PanelTitle("Repetició")
        Segments("Cada setmana", "Un sol cop", !oneShot, { onMode(!it) })
        if (oneShot) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            EditorDetailRow(
                "Data",
                dateLabel(selectedDate),
                onDatePicker, leading = {
                    Icon(Icons.Default.DateRange, null, tint = RadioOrange, modifier = Modifier.size(24.dp))
                },
                modifier = Modifier.testTag("alarm-editor-date")
            )
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val size = if (LocalDensity.current.fontScale >= 1.8f) 56.dp else 48.dp
                val renderDay: @Composable (Int) -> Unit = { index ->
                    val day = index + 1
                    DayChip(index, size, day in repeatDays) {
                        onDays(if (day in repeatDays) repeatDays - day else repeatDays + day)
                    }
                }
                if (maxWidth >= size * 7 + 12.dp) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        SHORT_DAYS_CA.indices.forEach { renderDay(it) }
                    }
                } else if (maxWidth >= size * 4 + 12.dp) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                            (0..3).forEach { renderDay(it) }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                            (4..6).forEach { renderDay(it) }
                        }
                    }
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SHORT_DAYS_CA.indices.forEach { renderDay(it) }
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                DayPreset("Cada dia", repeatDays.sorted() == EVERY_DAY) { onDays(EVERY_DAY) }
                DayPreset("Feiners", repeatDays.sorted() == WEEKDAYS) { onDays(WEEKDAYS) }
                DayPreset("Cap de setmana", repeatDays.sorted() == WEEKEND) { onDays(WEEKEND) }
            }
        }
    }
}

@Composable
private fun DayChip(index: Int, size: androidx.compose.ui.unit.Dp, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(size)
            .clip(CircleShape)
            .toggleable(selected, role = Role.Checkbox, onValueChange = { onClick() })
            .semantics { contentDescription = LONG_DAYS_CA[index] },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.size(size - 6.dp),
            shape = CircleShape,
            color = if (selected) RadioOrange else RadioSurfaceHigh,
            border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    SHORT_DAYS_CA[index], style = MaterialTheme.typography.labelLarge,
                    color = if (selected) RadioOnAccent else RadioMuted,
                    modifier = Modifier.clearAndSetSemantics { }
                )
            }
        }
    }
}

@Composable
private fun DayPreset(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = null, tint = RadioOrange, modifier = Modifier.size(14.dp))
            Spacer(Modifier.size(4.dp))
        }
        Text(label, color = if (selected) RadioOrange else RadioMuted, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun SourcePanel(
    stations: List<Station>, reserveStations: List<Station>, selectedStation: Station?, usesRadio: Boolean, ringtoneTitle: String,
    fallbackIds: List<String>, onSource: (Boolean) -> Unit, onStation: (Station) -> Unit,
    onFallback: (String) -> Unit, onRingtone: () -> Unit
) {
    var stationMenuOpen by remember { mutableStateOf(false) }
    var reserveOpen by rememberSaveable { mutableStateOf(false) }
    Panel {
        PanelTitle("So de l'alarma")
        Segments("Ràdio", "To del sistema", usesRadio, onSource, Icons.Default.Radio, Icons.Default.Alarm)
        if (!usesRadio) {
            EditorDetailRow("To seleccionat", ringtoneTitle, onRingtone, leading = {
                Icon(Icons.Default.Alarm, null, tint = RadioOrange, modifier = Modifier.size(24.dp))
            })
        } else {
            Box {
                EditorDetailRow("Emissora", selectedStation?.name ?: "Tria una emissora", { stationMenuOpen = true },
                    leading = { selectedStation?.let { StationLogo(it, 40.dp) } },
                    modifier = Modifier.testTag("alarm-editor-station")
                )
                DropdownMenu(expanded = stationMenuOpen, onDismissRequest = { stationMenuOpen = false }) {
                    stations.forEach { station ->
                        DropdownMenuItem(text = { Text(station.name) }, onClick = {
                            onStation(station)
                            stationMenuOpen = false
                        })
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            EditorOptionRow(
                "Emissores de reserva",
                if (fallbackIds.isEmpty()) "Cap" else fallbackIds.size.toString(),
                onClick = { reserveOpen = !reserveOpen },
                expanded = reserveOpen,
                modifier = Modifier.testTag("alarm-editor-reserve")
            )
            if (reserveOpen) {
                val candidates = reserveStations.filter { it.id != selectedStation?.id }
                Text("Si falla l'emissora principal.", style = MaterialTheme.typography.bodySmall, color = RadioMuted)
                if (candidates.isEmpty()) {
                    Text("Cap altra emissora disponible.", style = MaterialTheme.typography.bodySmall, color = RadioMuted)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        candidates.forEach { station ->
                            val chosen = station.id in fallbackIds
                            Surface(
                                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                    .toggleable(chosen, role = Role.Checkbox, onValueChange = { onFallback(station.id) }),
                                shape = RoundedCornerShape(12.dp),
                                color = if (chosen) RadioOrangeDeep.copy(alpha = 0.25f) else RadioSurfaceHigh,
                                border = BorderStroke(1.dp, if (chosen) RadioOrangeDeep else MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    Modifier.heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (chosen) {
                                        Icon(Icons.Default.Check, null, tint = RadioOrange, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(5.dp))
                                    }
                                    Text(station.name, style = MaterialTheme.typography.labelLarge, color = if (chosen) RadioOrange else RadioText)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorDetailRow(
    label: String, value: String, onClick: () -> Unit,
    leading: (@Composable () -> Unit)? = null, modifier: Modifier = Modifier
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp).padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(label, color = RadioMuted, style = MaterialTheme.typography.bodySmall)
            Text(value, color = RadioText, style = MaterialTheme.typography.titleMedium)
        }
        Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = RadioMuted)
    }
}

@Composable
private fun EditorOptionRow(
    title: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier, expanded: Boolean? = null
) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .then(if (expanded == null) Modifier else Modifier.semantics {
                stateDescription = if (expanded) "Desplegat" else "Tancat"
            })
            .heightIn(min = 48.dp).padding(horizontal = 2.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = RadioText)
        Text(value, style = MaterialTheme.typography.titleSmall, color = if (expanded == null) RadioOrange else RadioMuted)
        Icon(
            if (expanded == null) Icons.Default.KeyboardArrowRight else Icons.Default.KeyboardArrowDown,
            contentDescription = null, tint = RadioMuted
        )
    }
}

@Composable
private fun VolumePanel(
    volumePercent: Int, fadeSeconds: Int, stopAfterMinutes: Int?, snoozeMinutes: Int,
    onVolume: (Int) -> Unit, onFade: (Int) -> Unit, onStop: (Int?) -> Unit, onSnooze: (Int) -> Unit
) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Volum", style = MaterialTheme.typography.titleMedium, color = RadioText, modifier = Modifier.weight(1f))
            Text("$volumePercent%", style = MaterialTheme.typography.titleMedium, color = RadioOrange)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.VolumeUp, contentDescription = null, tint = RadioMuted)
            CronosSlider(
                value = volumePercent.toFloat(),
                onValueChange = { onVolume(it.roundToInt().coerceIn(0, 100)) },
                valueRange = 0f..100f, steps = 19,
                modifier = Modifier.weight(1f).semantics { contentDescription = "Volum de l'alarma" }
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ValueMenuRow("Volum gradual", fadeSeconds, AppSettings.FADE_OPTIONS_SECONDS, { if (it == 0) "No" else "$it s" }, onFade)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ValueMenuRow("Aturada automàtica", stopAfterMinutes, listOf<Int?>(null, 15, 30, 45, 60, 90),
            { if (it == null) "No" else "$it min" }, onStop)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ValueMenuRow("Temps d’ajornament", snoozeMinutes,
            (Schedule.SNOOZE_OPTIONS_MINUTES + snoozeMinutes).distinct().sorted(), { "$it min" }, onSnooze)
    }
}

@Composable
private fun <T> ValueMenuRow(label: String, value: T, values: List<T>, display: (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        EditorOptionRow(label, display(value), { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            values.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(display(choice)) },
                    leadingIcon = { if (choice == value) Icon(Icons.Default.Check, null, tint = RadioOrange) },
                    onClick = { onSelect(choice); open = false }
                )
            }
        }
    }
}

@Composable
private fun EnabledPanel(enabled: Boolean, onEnabled: (Boolean) -> Unit) {
    Panel {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Alarma activada", style = MaterialTheme.typography.titleSmall, color = RadioText, modifier = Modifier.weight(1f))
            Switch(
                checked = enabled, onCheckedChange = onEnabled,
                modifier = Modifier.semantics { contentDescription = "Alarma activada" },
                colors = SwitchDefaults.colors(checkedThumbColor = RadioOrange, checkedTrackColor = RadioOrange.copy(alpha = 0.45f))
            )
        }
    }
}

@Composable
private fun EditActions(onTest: () -> Unit, onDelete: () -> Unit) {
    Panel {
        Surface(onClick = onTest, modifier = Modifier.fillMaxWidth(), color = RadioSurfaceHigh, shape = RoundedCornerShape(14.dp)) {
            Row(
                Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.PlayArrow, null, tint = RadioOrange)
                Text("Prova l'alarma", color = RadioText, style = MaterialTheme.typography.titleMedium)
            }
        }
        Text(
            "Sonarà d'aquí a 5 segons amb els ajustos desats.",
            style = MaterialTheme.typography.bodySmall, color = RadioMuted
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        TextButton(onClick = onDelete, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(Icons.Default.Delete, null, tint = RadioRed)
            Spacer(Modifier.size(8.dp))
            Text("Elimina l'alarma", color = RadioRed)
        }
    }
}
