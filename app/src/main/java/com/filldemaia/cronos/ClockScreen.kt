package com.filldemaia.cronos

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filldemaia.cronos.radio.ui.components.ScreenTitle
import com.filldemaia.cronos.radio.ui.theme.EgeuGold
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private data class ClockReading(val time: String, val digitalTime: String, val date: String, val greeting: String)

private fun clockReading(showSeconds: Boolean): ClockReading {
    val calendar = Calendar.getInstance()
    val hour = calendar.get(Calendar.HOUR_OF_DAY)
    val minute = calendar.get(Calendar.MINUTE)
    val second = calendar.get(Calendar.SECOND)
    return ClockReading(
        time = CatalanTimeFormatter.formatTime(hour, minute, if (showSeconds) second else 0),
        digitalTime = String.format(Locale.ROOT, "%02d:%02d", hour, minute),
        date = CatalanDateFormatter.todayWithYear(Date(calendar.timeInMillis)),
        greeting = greetingFor(hour)
    )
}

@Composable
fun ClockScreen(settings: SettingsRepository) {
    var reading by remember(settings) { mutableStateOf(clockReading(settings.showSecondsWritten)) }
    var hourSize by remember(settings) { mutableFloatStateOf(settings.hourSize) }
    LaunchedEffect(settings) {
        var lastMinute = -1L
        var lastWritten = settings.showSecondsWritten
        while (true) {
            hourSize = settings.hourSize
            val written = settings.showSecondsWritten
            val now = System.currentTimeMillis()
            val minute = now / 60_000L
            if (written || minute != lastMinute || written != lastWritten) {
                // Data, salutació i hora provenen del mateix instant; no hi ha duplicats invisibles.
                reading = clockReading(written)
                lastMinute = minute
                lastWritten = written
            }
            delay(1000L - now % 1000L)
        }
    }
    FlowingClockLayout(
        currentTime = reading.time,
        digitalTime = reading.digitalTime,
        currentDate = reading.date,
        greeting = reading.greeting,
        hourFontSize = hourSize.sp,
        fontFamily = MaterialTheme.typography.bodyLarge.fontFamily,
    )
}

/** A single, scrollable composition at every width and font scale. */
@Composable
internal fun FlowingClockLayout(
    currentTime: String,
    digitalTime: String,
    currentDate: String,
    greeting: String,
    hourFontSize: TextUnit,
    fontFamily: FontFamily?,
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        val availableHeight = maxHeight
        Column(
            modifier = Modifier.widthIn(max = 820.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).heightIn(min = availableHeight),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    ScreenTitle(kicker = "", title = "Rellotge", subtitle = "Hora tradicional catalana")
                }
                Image(
                    painter = painterResource(R.drawable.logo_tll),
                    contentDescription = "Logotip TLL",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(48.dp)
                        .background(Color.White, CircleShape)
                        .border(2.dp, Color.Black, CircleShape)
                        .padding(6.dp)
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    greeting,
                    color = EgeuGold,
                    style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            digitalTime,
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = fontFamily, fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = currentTime,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = fontFamily,
                                fontSize = hourFontSize,
                                lineHeight = hourFontSize * 1.24f,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Text(
                    text = "${stringResource(R.string.before_date).trim()} $currentDate",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                )
            }
            // Reservem aire real, no una imatge ni una còpia del text.
            Spacer(Modifier.height(20.dp))
        }
    }
}

private fun greetingFor(hour: Int): String = when (hour) {
    in 5..11 -> "Bon dia, Catalunya!"
    in 12..14 -> "Bon migdia!"
    in 15..18 -> "Bona tarda!"
    in 19..20 -> "Bon vespre!"
    else -> "Bona nit!"
}
