package com.filldemaia.cronos.radio.domain.playback

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Serializes allocation and cancellation cleanup of the fixed private ring-buffer path. */
internal class RadioBufferAllocator {
    private val lock = Mutex()

    suspend fun open(dispatcher: CoroutineDispatcher, create: () -> DiskRingBuffer): DiskRingBuffer = lock.withLock {
        var allocated: DiskRingBuffer? = null
        try {
            // withContext may discard a successfully opened file when its caller
            // is cancelled. Retain the reference until that handoff succeeds.
            withContext(dispatcher) { create().also { allocated = it } }
        } catch (error: CancellationException) {
            withContext(NonCancellable + dispatcher) { allocated?.close() }
            throw error
        }
    }
}

/** A new attempt has no decoder until its own source is successfully attached. */
internal class PlayerSourceFence {
    private var attachedAttempt: Int? = null

    fun detach() { attachedAttempt = null }
    fun attach(attempt: Int) { attachedAttempt = attempt }
    fun accepts(attempt: Int): Boolean = attachedAttempt == attempt
}
