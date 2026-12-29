package com.filldemaia.cronos.radio.data.repository

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import com.filldemaia.cronos.radio.data.local.AppJson
import com.filldemaia.cronos.radio.data.local.PreferenceKeys
import com.filldemaia.cronos.radio.data.local.radioDataStore
import com.filldemaia.cronos.radio.data.model.AlarmLog
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer

class ReliabilityRepository(private val context: Context) {

    val oemAcknowledged: Flow<Boolean> = context.radioDataStore.data.map { prefs ->
        prefs[PreferenceKeys.OEM_ACK] ?: false
    }

    val onboarded: Flow<Boolean> = context.radioDataStore.data.map { prefs ->
        prefs[PreferenceKeys.ONBOARDED] ?: false
    }

    // A successful DataStore edit is the source of truth. Long-lived data
    // collectors have missed a committed alarm-log change on Android 15:
    // a fresh data.first() saw the new entry after a waiting observer timed out.
    // All alarm-log writes in this process use this AppContainer singleton.
    // Signal only completed edits and read a fresh snapshot for each signal.
    // StateFlow retains only one revision; concurrent edits remain atomic in
    // DataStore, and a conflated signal still reads the latest committed list.
    private val logRevision = MutableStateFlow(0L)
    val logs: Flow<List<AlarmLog>> = logRevision.map { currentLogs() }.distinctUntilChanged()

    suspend fun currentOemAcknowledged(): Boolean = oemAcknowledged.first()

    suspend fun setOemAcknowledged(value: Boolean) {
        context.radioDataStore.edit { it[PreferenceKeys.OEM_ACK] = value }
    }

    suspend fun setOnboarded(value: Boolean) {
        context.radioDataStore.edit { it[PreferenceKeys.ONBOARDED] = value }
    }

    suspend fun currentLogs(): List<AlarmLog> =
        decodeLogs(context.radioDataStore.data.first()[PreferenceKeys.ALARM_LOGS])

    suspend fun addLog(log: AlarmLog) {
        commitLogEdit { prefs ->
            val all = (listOf(log) + decodeLogs(prefs[PreferenceKeys.ALARM_LOGS]))
                .distinctBy { it.id }
                .sortedByDescending { it.actualAtMillis }
                .take(MAX_LOGS)
            prefs[PreferenceKeys.ALARM_LOGS] =
                AppJson.encodeToString(ListSerializer(AlarmLog.serializer()), all)
        }
    }

    suspend fun clearLogs() {
        commitLogEdit { it[PreferenceKeys.ALARM_LOGS] = "" }
    }

    /** The small atomic log write and its observer signal must complete as a
     * pair even if the alarm service is dismissed during DataStore's commit.
     * Do not swallow cancellation: check before starting and after publishing. */
    private suspend fun commitLogEdit(change: (MutablePreferences) -> Unit) {
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) {
            context.radioDataStore.edit { change(it) }
            logRevision.update { it + 1L }
        }
        currentCoroutineContext().ensureActive()
    }

    private fun decodeLogs(raw: String?): List<AlarmLog> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            AppJson.decodeFromString(ListSerializer(AlarmLog.serializer()), raw)
        }.getOrElse { emptyList() }
    }

    private companion object {
        const val MAX_LOGS = 60
    }
}
