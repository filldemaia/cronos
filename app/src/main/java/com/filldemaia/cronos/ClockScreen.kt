package com.filldemaia.cronos

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.filldemaia.cronos.ui.theme.DayPhase
import com.filldemaia.cronos.ui.theme.MiddayPalette
import com.filldemaia.cronos.ui.theme.paletteForPhase
import com.filldemaia.cronos.ui.theme.phaseFor
import java.util.Calendar
import java.util.Date
import kotlinx.coroutines.delay

/**
 * El rellotge de Cronos, amb el mateix funcionament de sempre: hora
 * tradicional catalana, salutació, data i gradient de fons que canvia amb
 * la llum solar segons la ubicació triada. Només s'ha adaptat la tipografia
 * i l'ordre dels elements per integrar-lo amb la resta de l'app.
 */
@Composable
fun ClockScreen(settings: SettingsRepository) {
    var currentTime by remember { mutableStateOf(CatalanTimeFormatter.getCurrentTimeInCatalan()) }
    var currentDate by remember { mutableStateOf(CatalanDateFormatter.todayWithYear()) }

    // Paleta del moment del dia com a estat: quan es creua una franja de
    // llum solar es canvia sola i el gradient ho anima amb transició suau.

    // Loop de segon a segon. Només es refà la feina que ha canviat.
    LaunchedEffect(settings) {
        var lastMinute = -1L
        var lastDayKey = -1
        while (true) {
            val now = Date()
            val calendar = Calendar.getInstance()
            val hour = calendar.get(Calendar.HOUR_OF_DAY)
            val minute = calendar.get(Calendar.MINUTE)
            val seconds = calendar.get(Calendar.SECOND)
            val minuteKey = now.time / 60_000
            val dayKey = calendar.get(Calendar.DAY_OF_YEAR) +
                calendar.get(Calendar.YEAR) * 1000

            if (dayKey != lastDayKey) {
                currentDate = CatalanDateFormatter.todayWithYear(now)
                lastDayKey = dayKey
            }

            val writtenSeconds = settings.showSecondsWritten
            if (writtenSeconds || minuteKey != lastMinute) {
                currentTime = CatalanTimeFormatter.formatTime(
                    hour, minute, if (writtenSeconds) seconds else 0
                )
                lastMinute = minuteKey
            }

            delay(1000)
        }
    }

    val currentTextShadow = NoShadow

    val fontFamily = MaterialTheme.typography.bodyLarge.fontFamily
    val greeting = greetingFor(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
    var contentCenterY by remember { mutableStateOf(0f) }
    var dateBottomY by remember { mutableStateOf(0f) }
    var imageTopY by remember { mutableStateOf(0f) }
    val hourOffset = with(LocalDensity.current) {
        if (dateBottomY > 0f && imageTopY > dateBottomY && contentCenterY > 0f) {
            ((dateBottomY + imageTopY) / 2f - contentCenterY).toDp()
        } else {
            0.dp
        }
    }

    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // El disseny original es conserva en telèfons amb prou espai.
        // En horitzontal, tauleta, pantalla petita o text ampliat, no
        // mesurem posicions globals ni superposem l'hora amb el símbol.
        if (useFlowingClock(maxWidth.value, maxHeight.value, fontScale)) {
            FlowingClockLayout(
                currentTime = currentTime,
                currentDate = currentDate,
                greeting = greeting,
                hourFontSize = settings.hourSize.sp,
                fontFamily = fontFamily,
                shadow = currentTextShadow,
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { contentCenterY = it.positionInWindow().y + it.size.height / 2f }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Títol de pàgina, a dalt de tot, amb la mateixa veu tipogràfica.
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            com.filldemaia.cronos.radio.ui.components.ScreenTitle(
                                kicker = "", title = "Rellotge", subtitle = "Hora tradicional catalana"
                            )
                        }
                        Image(
                            painter = painterResource(R.drawable.logo_tll),
                            contentDescription = "Logotip TLL",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(52.dp)
                                .background(Color.White, CircleShape)
                                .border(2.dp, Color.Black, CircleShape)
                                .padding(7.dp)
                        )
                    }

                    Spacer(modifier = Modifier.weight(0.25f))

                    Text(
                        text = greeting,
                        style = GreetingStyle.copy(shadow = currentTextShadow, fontFamily = fontFamily),
                        color = Color.White,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = buildAnnotatedString {
                            withStyle(DateStyle.copy(shadow = currentTextShadow, fontFamily = fontFamily).toSpanStyle()) {
                                append(stringResource(R.string.before_date).trim())
                                append(" ")
                                append(currentDate.replaceFirst(", ", ",\n"))
                            }
                        },
                        color = Color.White,
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                            .onGloballyPositioned { dateBottomY = it.positionInWindow().y + it.size.height },
                    )

                    // Hero: l'hora catalana, mida regulable des de Configuració.
                    Spacer(modifier = Modifier.weight(0.83f))
                    // Conserva l'espai original perquè la salutació i la data no es moguin.
                    ClockTimeDisplay(
                        currentTime, settings.hourSize.sp,
                        fontFamily, currentTextShadow,
                        modifier = Modifier.alpha(0f).clearAndSetSemantics { }
                    )

                    Box(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Image(
                            painter = painterResource(R.drawable.donec_perficiam),
                            contentDescription = null,
                            modifier = Modifier.padding(top = 12.dp).fillMaxWidth(0.6f)
                                .aspectRatio(1045f / 735f).alpha(0f)
                        )
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth().fillMaxHeight(0.5f).align(Alignment.BottomCenter),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.donec_perficiam),
                        contentDescription = "Donec perficiam",
                        modifier = Modifier.fillMaxWidth(0.6f).aspectRatio(1045f / 735f)
                            .alpha(0.45f)
                            .onGloballyPositioned { imageTopY = it.positionInWindow().y }
                    )
                }
                ClockTimeDisplay(
                    currentTime, settings.hourSize.sp,
                    fontFamily, currentTextShadow,
                    modifier = Modifier.align(Alignment.Center).offset(y = hourOffset).padding(horizontal = 18.dp)
                )
            }
        }
    }
}

/**
 * El rellotge en flux: cada element reserva el seu espai real.
 * El scroll permet llegir també amb una font ampliada o poca alçada.
 */
@Composable
internal fun FlowingClockLayout(
    currentTime: String,
    currentDate: String,
    greeting: String,
    hourFontSize: TextUnit,
    fontFamily: FontFamily?,
    shadow: Shadow,
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        val sideBySide = maxWidth >= 600.dp && maxWidth > maxHeight
        Column(
            modifier = Modifier.widthIn(max = 920.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    com.filldemaia.cronos.radio.ui.components.ScreenTitle(
                        kicker = "", title = "Rellotge", subtitle = "Hora tradicional catalana"
                    )
                }
                Image(
                    painter = painterResource(R.drawable.logo_tll),
                    contentDescription = "Logotip TLL",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(52.dp)
                        .background(Color.White, CircleShape)
                        .border(2.dp, Color.Black, CircleShape)
                        .padding(7.dp)
                )
            }
            Text(
                text = greeting,
                style = GreetingStyle.copy(shadow = shadow, fontFamily = fontFamily),
                color = Color.White,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
            Text(
                text = buildAnnotatedString {
                    withStyle(DateStyle.copy(shadow = shadow, fontFamily = fontFamily).toSpanStyle()) {
                        append(stringResource(R.string.before_date).trim())
                        append(" ")
                        append(currentDate.replaceFirst(", ", ",\n"))
                    }
                },
                color = Color.White,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            )
            if (sideBySide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.weight(1f)) {
                        ClockTimeDisplay(currentTime, hourFontSize, fontFamily, shadow)
                    }
                    FlowingClockSymbol(Modifier.weight(0.65f))
                }
            } else {
                ClockTimeDisplay(currentTime, hourFontSize, fontFamily, shadow)
                FlowingClockSymbol(Modifier.widthIn(max = 320.dp).fillMaxWidth(0.65f))
            }
        }
    }
}

@Composable
private fun FlowingClockSymbol(modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(R.drawable.donec_perficiam),
            contentDescription = "Donec perficiam",
            contentScale = ContentScale.Fit,
            modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth()
                .aspectRatio(1045f / 735f).alpha(0.45f)
        )
    }
}

@Composable
private fun ClockTimeDisplay(
    currentTime: String,
    hourFontSize: TextUnit,
    fontFamily: FontFamily?,
    shadow: Shadow,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = currentTime,
            style = TextStyle(
                fontFamily = fontFamily,
                fontSize = hourFontSize,
                lineHeight = hourFontSize * 1.18f,
                fontWeight = FontWeight.SemiBold,
                shadow = shadow,
            ),
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        )
    }
}

private val TextShadow = Shadow(
    color = Color(0xCC000000),
    offset = Offset(0f, 1f),
    blurRadius = 5f,
)

private val NoShadow = Shadow(Color.Transparent, Offset.Zero, 0f)

private val DateStyle = TextStyle(
    fontSize = 18.sp,
    fontWeight = FontWeight.Medium,
)

private val GreetingStyle = TextStyle(
    fontSize = 20.sp,
    fontWeight = FontWeight.Medium,
)

private const val MIDDAY_SCRIM_ALPHA = 0.12f

private fun greetingFor(hour: Int): String = when (hour) {
    in 5..11 -> "Bon dia, Catalunya!"
    in 12..14 -> "Bon migdia!"
    in 15..18 -> "Bona tarda!"
    in 19..20 -> "Bon vespre!"
    else -> "Bona nit!"
}
