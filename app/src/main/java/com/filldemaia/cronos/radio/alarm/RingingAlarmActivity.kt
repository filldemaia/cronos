package com.filldemaia.cronos.radio.alarm

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.filldemaia.cronos.radio.RadioApp
import com.filldemaia.cronos.radio.playback.PlaybackCommands
import com.filldemaia.cronos.radio.playback.PlaybackService
import com.filldemaia.cronos.radio.ui.theme.CronosTheme

/** Dedicated lock-screen surface. The actual sound remains owned by the service. */
class RingingAlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        val store = (application as RadioApp).container.playbackStateStore
        val instance = intent.getLongExtra(PlaybackCommands.EXTRA_ALARM_INSTANCE, -1)
        setContent {
            CronosTheme {
                val snapshot by store.state.collectAsState()
                LaunchedEffect(snapshot.isScheduled, snapshot.startedAtMillis) {
                    if (!snapshot.isScheduled || snapshot.startedAtMillis != instance) finish()
                }
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), contentAlignment = Alignment.Center) {
                        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(if (snapshot.isTest) "Alarma de prova" else "Alarma",
                                style = MaterialTheme.typography.titleLarge)
                            Text(snapshot.scheduledLabel?.substringBefore(" ·") ?: "",
                                style = MaterialTheme.typography.displayLarge)
                            Text(snapshot.station?.name ?: "Cronos", style = MaterialTheme.typography.titleMedium)
                            Text(snapshot.errorMessage ?: snapshot.statusText,
                                style = MaterialTheme.typography.bodyMedium)
                            if (!snapshot.isLocalAlarm && snapshot.isPlaying) {
                                OutlinedButton(onClick = { send(PlaybackCommands.ACTION_ALARM_CONTINUE, instance) },
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                    Text("Continua com a multimèdia")
                                }
                            }
                            Button(onClick = { send(PlaybackCommands.ACTION_ALARM_SNOOZE, instance) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                Text("Ajornar ${snapshot.snoozeMinutes} ${if (snapshot.snoozeMinutes == 1) "minut" else "minuts"}")
                            }
                            OutlinedButton(onClick = { send(PlaybackCommands.ACTION_ALARM_DISMISS, instance) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                Text("Atura l'alarma")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun send(action: String, instance: Long) {
        startService(PlaybackCommands.authorize(Intent(this, PlaybackService::class.java).apply {
            this.action = action
            putExtra(PlaybackCommands.EXTRA_ALARM_INSTANCE, instance)
        }))
    }
}
