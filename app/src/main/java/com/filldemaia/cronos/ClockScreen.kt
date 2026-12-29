package com.filldemaia.cronos

import android.animation.ValueAnimator
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.filldemaia.cronos.radio.ui.components.ScreenTitle
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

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
fun ClockScreen(settings: SettingsRepository, visible: Boolean = true) {
    var reading by remember(settings) { mutableStateOf(clockReading(settings.showSecondsWritten)) }
    var hourSize by remember(settings) { mutableFloatStateOf(settings.hourSize) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(settings, visible, lifecycle) {
        if (!visible) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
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
                // El text continua vinculat a l'hora de paret, no a una animació.
                delay(1000L - now % 1000L)
            }
        }
    }
    FlowingClockLayout(
        currentTime = reading.time,
        minute = reading.minute,
        currentDate = reading.date,
        greeting = reading.greeting,
        hourFontSize = hourSize.sp,
        fontFamily = MaterialTheme.typography.bodyLarge.fontFamily,
        animateFace = visible,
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
    animateFace: Boolean = false,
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
                        QuarterFace(minute, Modifier.size(230.dp), animate = animateFace)
                    }
                }
            } else {
                ClockWords(currentTime, currentDate, greeting, hourFontSize, fontFamily,
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp), TextAlign.Center)
                Spacer(Modifier.height(graphicGap))
                QuarterFace(minute, Modifier.size(faceSize), animate = animateFace)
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

private val QuarterTrack = Color(0xFF365C6E)
private val QuarterComplete = Color(0xFF478BA7)
private val QuarterActive = Color(0xFF89D3E2)
private val QuarterPearl = Color(0xFFEDF5F4)
private val QuarterLogo = Color(0xFF548CA1)
private val QuarterBluePulse = Color(0xFFA8F0FF)
private val QuarterGoldPulse = Color(0xFFF8D38D)

/** El símbol i la llum són decoratius: TalkBack conserva una única hora escrita. */
@Composable
internal fun QuarterFace(
    minute: Int,
    modifier: Modifier,
    animate: Boolean = false,
    fixedFrame: QuarterLightFrame? = null,
) {
    val logo = ImageBitmap.imageResource(R.drawable.logo_tll)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var inWindow by remember { mutableStateOf(false) }
    // Read only in the drawing pass: the seconds never recompose the screen.
    val lightFrame = remember { mutableStateOf<QuarterLightFrame?>(null) }
    LaunchedEffect(animate, inWindow, lifecycle) {
        if (!animate || !inWindow) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                while (isActive) {
                    if (!ValueAnimator.areAnimatorsEnabled()) {
                        lightFrame.value = null
                        delay(1_000L)
                        continue
                    }
                    // Use the infinite-animation policy so UI tests can settle.
                    withInfiniteAnimationFrameNanos {
                        val calendar = Calendar.getInstance()
                        val millis = calendar.get(Calendar.SECOND) * 1_000 + calendar.get(Calendar.MILLISECOND)
                        lightFrame.value = quarterLightFrame(calendar.get(Calendar.MINUTE), millis)
                    }
                    // Enough for a 60-second revolution, without a 120 Hz redraw loop.
                    delay(30L)
                }
            } finally {
                lightFrame.value = null
            }
        }
    }
    Canvas(modifier.testTag("clock-quarter-face").onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInWindow()
        inWindow = bounds.width > 0f && bounds.height > 0f
    }) {
        val frame = fixedFrame ?: lightFrame.value
        val localMinute = frame?.minute ?: minute
        val pulse = frame?.pulse ?: 0f
        val pulseColor = if (frame?.golden == true) QuarterGoldPulse else QuarterBluePulse
        val diameter = size.minDimension * 0.88f
        val radius = diameter / 2f
        val middle = center
        val width = size.minDimension * 0.043f
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0xFF103243), Color.Transparent), center = middle, radius = radius * 1.13f),
            radius = radius * 1.13f,
            center = middle
        )
        val corner = Offset(middle.x - radius, middle.y - radius)
        val bounds = Size(diameter, diameter)
        val stroke = Stroke(width = width, cap = StrokeCap.Round)
        val sweep = 72f
        // Layered translucent strokes give a soft halo; no expensive blur or offscreen bitmap.
        if (pulse > 0f) {
            for ((scale, opacity) in listOf(2.8f to .035f, 2.0f to .07f, 1.45f to .13f)) {
                repeat(4) { quarter ->
                    drawArc(pulseColor.copy(alpha = pulse * opacity), -81f + quarter * 90f,
                        sweep, false, corner, bounds, style = Stroke(width * scale, cap = StrokeCap.Round))
                }
            }
        }
        val empty = lerp(QuarterTrack, pulseColor, pulse * .94f)
        val filled = lerp(QuarterComplete, pulseColor, pulse * .94f)
        repeat(4) { quarter ->
            val start = -81f + quarter * 90f
            val progress = quarterProgress(localMinute, quarter)
            if (progress in 0.0001f..0.9999f) {
                // Soft transition centred on the real minute. Rotate brush and arc together.
                val head = sweep * progress
                val before = ((head - 2f) / 360f).coerceIn(0f, 1f)
                val after = ((head + 2f) / 360f).coerceIn(0f, 1f)
                rotate(start, middle) {
                    val brush = Brush.sweepGradient(
                        0f to filled, before to filled, after to empty,
                        .97f to empty, .98f to filled, 1f to filled, center = middle
                    )
                    drawArc(brush, 0f, sweep, false, corner, bounds, style = stroke)
                }
            } else {
                drawArc(if (progress == 1f) filled else empty, start, sweep, false, corner, bounds, style = stroke)
            }
        }
        if (frame != null) {
            val stops = quarterLightStops(frame.headAngle).map { stop ->
                val intensity = stop.strength * (1f - pulse * .85f)
                stop.position to lerp(QuarterActive, QuarterPearl, stop.strength * stop.strength)
                    .copy(alpha = intensity)
            }.toTypedArray()
            val light = Brush.sweepGradient(*stops, center = middle)
            // The light follows the existing quarter strokes; no extra ring or point.
            repeat(4) { quarter ->
                val start = -81f + quarter * 90f
                drawArc(light, start, sweep, false, corner, bounds, alpha = .12f,
                    style = Stroke(width * 1.7f, cap = StrokeCap.Round))
                drawArc(light, start, sweep, false, corner, bounds, style = stroke)
            }
        }
        // Reuse the exact existing TLL silhouette, in the same colour as the face.
        val logoHeight = (diameter * .32f).roundToInt().coerceAtLeast(1)
        val logoWidth = (logoHeight * logo.width.toFloat() / logo.height).roundToInt().coerceAtLeast(1)
        drawImage(
            image = logo,
            dstOffset = IntOffset((middle.x - logoWidth / 2f).roundToInt(), (middle.y - logoHeight / 2f).roundToInt()),
            dstSize = IntSize(logoWidth, logoHeight),
            colorFilter = ColorFilter.tint(lerp(QuarterLogo, pulseColor, pulse * .87f))
        )
    }
}

private fun greetingFor(hour: Int): String = when (hour) {
    in 5..11 -> "Bon dia, Catalunya!"
    in 12..14 -> "Bon migdia!"
    in 15..18 -> "Bona tarda!"
    in 19..20 -> "Bon vespre!"
    else -> "Bona nit!"
}
