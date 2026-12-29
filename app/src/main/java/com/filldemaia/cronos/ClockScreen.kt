package com.filldemaia.cronos

import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.filldemaia.cronos.radio.ui.components.ScreenTitle
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

private data class ClockReading(val time: String, val minute: Int, val date: String, val greeting: String)

private fun clockReading(showSeconds: Boolean, calendar: Calendar = Calendar.getInstance()): ClockReading {
    val hour = calendar.get(Calendar.HOUR_OF_DAY)
    val minute = calendar.get(Calendar.MINUTE)
    val second = calendar.get(Calendar.SECOND)
    return ClockReading(
        time = CatalanTimeFormatter.formatTime(hour, minute, if (showSeconds) second else 0),
        minute = minute,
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
        var lastZone = ""
        var lastOffset = 0
        var lastWritten = settings.showSecondsWritten
        while (true) {
            hourSize = settings.hourSize
            val written = settings.showSecondsWritten
            val calendar = Calendar.getInstance()
            val now = calendar.timeInMillis
            val minute = now / 60_000L
            val zone = calendar.timeZone.id
            val offset = calendar.timeZone.getOffset(now)
            if (written || minute != lastMinute || written != lastWritten || zone != lastZone || offset != lastOffset) {
                // Data, text i arcs provenen del mateix instant, fins i tot si canvia la zona horària.
                reading = clockReading(written, calendar)
                lastMinute = minute
                lastWritten = written
                lastZone = zone
                lastOffset = offset
            }
            // No interpolació: l'arc representa els minuts reals i es reinicia a :00.
            delay(1000L - now % 1000L)
        }
    }
    FlowingClockLayout(
        currentTime = reading.time,
        minute = reading.minute,
        currentDate = reading.date,
        greeting = reading.greeting,
        hourFontSize = hourSize.sp,
        fontFamily = MaterialTheme.typography.bodyLarge.fontFamily,
    )
}

/** Proposal H: separate written-time and graphic regions, never a duplicated digital time. */
@Composable
internal fun FlowingClockLayout(
    currentTime: String,
    minute: Int,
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
        val sideBySide = maxWidth >= 500.dp && maxWidth > maxHeight && LocalDensity.current.fontScale < 1.3f
        val headerGap = (availableHeight * 0.06f).coerceIn(16.dp, 44.dp)
        val graphicGap = (availableHeight * 0.08f).coerceIn(24.dp, 64.dp)
        val faceSize = minOf(250.dp, maxWidth * 0.65f)
        Column(
            modifier = Modifier.widthIn(max = 920.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).heightIn(min = availableHeight),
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
            Spacer(Modifier.height(headerGap))
            if (sideBySide) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ClockWords(currentTime, currentDate, greeting, hourFontSize, fontFamily,
                        Modifier.weight(1.3f), TextAlign.Start)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        QuarterFace(minute, Modifier.size(230.dp))
                    }
                }
            } else {
                ClockWords(currentTime, currentDate, greeting, hourFontSize, fontFamily,
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp), TextAlign.Center)
                Spacer(Modifier.height(graphicGap))
                QuarterFace(minute, Modifier.size(faceSize))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ClockWords(
    time: String,
    date: String,
    greeting: String,
    hourFontSize: TextUnit,
    fontFamily: FontFamily?,
    modifier: Modifier,
    timeAlignment: TextAlign,
) {
    Column(modifier) {
        Text(greeting, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        Text(date.replaceFirstChar { it.titlecase(Locale.forLanguageTag("ca")) },
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(20.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(32.dp))
        Text(time,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontFamily = fontFamily, fontSize = hourFontSize, lineHeight = hourFontSize * 1.24f,
                fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onBackground, textAlign = timeAlignment,
            modifier = Modifier.fillMaxWidth().testTag("clock-written-hour"))
    }
}

private val QuarterTrack = Color(0xFF213D4E)
private val QuarterComplete = Color(0xFF478BA7)
private val QuarterActive = Color(0xFF89D3E2)

/** The face is decorative; TalkBack reads the written time, once, above it. */
@Composable
private fun QuarterFace(minute: Int, modifier: Modifier) {
    Canvas(modifier.testTag("clock-quarter-face")) {
        val diameter = size.minDimension * 0.88f
        val radius = diameter / 2f
        val middle = center
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0xFF103243), Color.Transparent), center = middle, radius = radius * 1.13f),
            radius = radius * 1.13f,
            center = middle
        )
        val corner = Offset(middle.x - radius, middle.y - radius)
        val bounds = Size(diameter, diameter)
        val stroke = Stroke(width = size.minDimension * 0.043f, cap = StrokeCap.Round)
        val sweep = 72f
        repeat(4) { quarter ->
            val start = -81f + quarter * 90f
            drawArc(QuarterTrack, start, sweep, false, corner, bounds, style = stroke)
            val progress = quarterProgress(minute, quarter)
            if (progress > 0f) {
                drawArc(if (progress == 1f) QuarterComplete else QuarterActive,
                    start, sweep * progress, false, corner, bounds, style = stroke)
            }
        }
        drawEstelada(middle, diameter * 0.20f)
    }
}

/** Nine stripes (four red), blue triangle and a white five-pointed star. */
private fun DrawScope.drawEstelada(middle: Offset, width: Float) {
    val height = width * 0.66f
    val left = middle.x - width / 2f
    val top = middle.y - height / 2f
    val stripeHeight = height / 9f
    for (stripe in 0 until 9) {
        drawRect(if (stripe % 2 == 0) Color(0xFFEACD55) else Color(0xFFC94343),
            Offset(left, top + stripe * stripeHeight), Size(width, stripeHeight))
    }
    val triangle = Path().apply {
        moveTo(left, top)
        lineTo(left + width * 0.46f, middle.y)
        lineTo(left, top + height)
        close()
    }
    drawPath(triangle, Color(0xFF30629F))
    val starCenter = Offset(left + width * 0.145f, middle.y)
    val starRadius = height * 0.20f
    val star = Path().apply {
        repeat(10) { point ->
            val angle = -PI / 2 + point * PI / 5
            val r = starRadius * if (point % 2 == 0) 1f else 0.42f
            val x = starCenter.x + (cos(angle) * r).toFloat()
            val y = starCenter.y + (sin(angle) * r).toFloat()
            if (point == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
    drawPath(star, Color.White)
}

private fun greetingFor(hour: Int): String = when (hour) {
    in 5..11 -> "Bon dia, Catalunya!"
    in 12..14 -> "Bon migdia!"
    in 15..18 -> "Bona tarda!"
    in 19..20 -> "Bon vespre!"
    else -> "Bona nit!"
}
