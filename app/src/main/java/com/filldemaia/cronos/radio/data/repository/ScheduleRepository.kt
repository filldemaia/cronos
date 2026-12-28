package com.filldemaia.cronos.radio.data.repository

import android.content.Context
import android.os.UserManager
import com.filldemaia.cronos.radio.data.local.AppJson
import com.filldemaia.cronos.radio.data.local.DeviceProtectedStore
import com.filldemaia.cronos.radio.data.local.PreferenceKeys
import com.filldemaia.cronos.radio.data.local.radioDataStore
import com.filldemaia.cronos.radio.data.model.Schedule
import com.filldemaia.cronos.radio.domain.schedule.AlarmLedger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer

/**
 * One authoritative atomic file, available both locked and unlocked.
 * CE is read once on migration; no later stale CE mirror can revive a fired
 * alarm or undo a deletion. Failed reads/writes are not treated as empty.
 */
class ScheduleRepository(
    private val context: Context,
    private val deviceProtectedStore: DeviceProtectedStore
) {
    private val mutex = Mutex()
    private val state = MutableStateFlow<List<Schedule>?>(null)

    val schedules: Flow<List<Schedule>> = flow {
        current()
        emitAll(state.filterNotNull())
    }

    suspend fun current(): List<Schedule> = withContext(Dispatchers.IO) {
        mutex.withLock { read() }
    }

    suspend fun active(): List<Schedule> = current().filter { it.enabled }
    suspend fun find(id: String): Schedule? = current().firstOrNull { it.id == id }

    suspend fun save(schedule: Schedule) {
        mutate { AlarmLedger.edit(it, schedule) }
    }

    suspend fun delete(id: String) {
        mutate { all -> all.filterNot { it.id == id } }
    }

    suspend fun setEnabled(id: String, enabled: Boolean) {
        mutate { all ->
            all.firstOrNull { it.id == id }?.let { AlarmLedger.edit(all, it.copy(enabled = enabled)) } ?: all
        }
    }

    suspend fun disableOneShot(id: String) {
        mutate { all ->
            all.firstOrNull { it.id == id && it.isOneShot }
                ?.let { AlarmLedger.edit(all, it.copy(enabled = false)) } ?: all
        }
    }

    suspend fun consume(incoming: Schedule, plannedAt: Long): Schedule? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val result = AlarmLedger.consume(read(), incoming, plannedAt) ?: return@withLock null
            persist(result.first)
            result.second
        }
    }

    suspend fun defer(ringing: Schedule, now: Long, token: String): Schedule? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val result = AlarmLedger.defer(read(), ringing, now, token) ?: return@withLock null
            persist(result.first)
            result.second
        }
    }

    suspend fun consumeSnooze(incoming: Schedule, plannedAt: Long, now: Long): Schedule? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val result = AlarmLedger.consumeSnooze(read(), incoming, plannedAt, now) ?: return@withLock null
                persist(result.first)
                result.second
            }
        }

    suspend fun cancelSnooze(incoming: Schedule) {
        mutate { AlarmLedger.cancelSnooze(it, incoming) }
    }

    private suspend fun mutate(change: (List<Schedule>) -> List<Schedule>) = withContext(Dispatchers.IO) {
        mutex.withLock { persist(change(read())) }
    }

    private suspend fun read(): List<Schedule> {
        deviceProtectedStore.loadAlarmLedger()?.let {
            state.value = it
            return it
        }
        val de = deviceProtectedStore.loadLegacySchedulesStrict()
        val unlocked = (context.getSystemService(Context.USER_SERVICE) as UserManager).isUserUnlocked
        if (!unlocked) {
            // No DE copy yet: do not accidentally mark an empty migration.
            if (de != null) persist(de)
            return de ?: emptyList()
        }
        val raw = context.radioDataStore.data.first()[PreferenceKeys.SCHEDULES]
        val ce = raw?.let { AppJson.decodeFromString(ListSerializer(Schedule.serializer()), it) }
        val migrated = if (ce == null) de.orEmpty() else AlarmLedger.migrate(ce, de.orEmpty())
        persist(migrated)
        return migrated
    }

    private suspend fun persist(all: List<Schedule>) {
        deviceProtectedStore.saveAlarmLedger(all)
        state.value = all
    }
}
