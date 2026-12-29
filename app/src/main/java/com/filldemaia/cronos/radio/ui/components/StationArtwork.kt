package com.filldemaia.cronos.radio.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.filldemaia.cronos.radio.data.local.StationLogoStore
import com.filldemaia.cronos.radio.data.model.Station
import com.filldemaia.cronos.radio.ui.theme.RadioMuted
import com.filldemaia.cronos.radio.ui.theme.RadioNight
import com.filldemaia.cronos.radio.ui.theme.RadioSurfaceHigh

/**
 * Station-branded cover, not an inferred programme. No network request is made.
 * A user-supplied landscape cover, if present, takes precedence over the local
 * vector background and the existing station logo (including custom logos).
 */
@Composable
fun StationArtwork(station: Station?, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    var artwork by remember(station?.id, station?.artworkFile) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(station?.id, station?.artworkFile) {
        if (station?.isCustom == true) {
            artwork = StationLogoStore.decodeArtwork(context, station.artworkFile)?.asImageBitmap()
        }
    }
    // Existing station palette, with a neutral night gradient for readability.
    val accent = station?.let { Color(it.colorArgb().toInt()).copy(alpha = 1f) } ?: RadioSurfaceHigh
    val background = Brush.linearGradient(
        listOf(lerp(RadioNight, accent, 0.26f), lerp(RadioNight, accent, 0.60f), RadioNight)
    )
    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(background)
            .clearAndSetSemantics {
                contentDescription = station?.let { "Portada de ${it.name}" } ?: "Portada del reproductor"
            },
        contentAlignment = Alignment.Center
    ) {
        val custom = artwork
        if (custom != null) {
            Image(bitmap = custom, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize())
        } else {
            // Decorative broadcast ripples are original vector artwork,
            // deliberately static (not a fake visualiser or level meter).
            Canvas(Modifier.fillMaxSize()) {
                val centre = Offset(size.width * 0.75f, size.height * 0.5f)
                val radius = size.height * 0.47f
                drawCircle(Color.White.copy(alpha = 0.07f), radius * 2.15f, centre)
                drawCircle(Color.White.copy(alpha = 0.06f), radius * 1.65f, centre)
                for (i in 1..4) {
                    drawCircle(Color.White.copy(alpha = 0.16f), radius * i * 0.63f, centre,
                        style = Stroke(width = 1.dp.toPx()))
                }
            }
            if (station != null) {
                val logoSize = (maxHeight * 0.68f).coerceAtMost(maxWidth * 0.55f)
                StationLogo(station, logoSize)
            } else {
                Text("È", style = MaterialTheme.typography.displayLarge, color = RadioMuted)
            }
        }
    }
}
