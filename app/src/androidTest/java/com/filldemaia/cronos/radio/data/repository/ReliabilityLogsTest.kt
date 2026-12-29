package com.filldemaia.cronos.radio.data.repository

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.filldemaia.cronos.radio.RadioApp
import com.filldemaia.cronos.radio.data.model.AlarmLog
import com.filldemaia.cronos.radio.data.model.AlarmOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Verify the ongoing observable log as well as a fresh persisted read. */
@RunWith(AndroidJUnit4::class)
class ReliabilityLogsTest {
    @Test
    fun observerSeesEachCommittedAlarmLogWithoutResubscribingAfterWrite() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<RadioApp>()
        check(app.packageName.endsWith(".debug"))
        val repository = app.container.reliabilityRepository
        repeat(3) {
            val id = "instrumented-log-${UUID.randomUUID()}"
            val now = System.currentTimeMillis()
            val expected = AlarmLog(id = id, scheduleId = id,
                scheduleLabel = "Registre de prova", stationName = "Prova local",
                plannedAtMillis = now, actualAtMillis = now,
                outcome = AlarmOutcome.SUCCESS, message = "Registre sintètic", isTest = true)
            val initial = CompletableDeferred<Unit>()
            val observer = async(Dispatchers.Default) {
                withTimeout(10_000) {
                    repository.logs.onEach { logs ->
                        if (!initial.isCompleted) {
                            assertFalse(logs.any { log -> log.id == id })
                            initial.complete(Unit)
                        }
                    }.first { logs -> logs.any { log -> log.id == id } }
                }
            }
            // Make sure this exact collector was already waiting before writing.
            withTimeout(5_000) { initial.await() }
            repository.addLog(expected)
            assertEquals(expected, observer.await().single { log -> log.id == id })
            assertEquals(expected, repository.currentLogs().single { log -> log.id == id })
        }
    }
}
