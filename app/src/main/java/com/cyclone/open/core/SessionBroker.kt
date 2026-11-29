package com.cyclone.open.core

import android.os.SystemClock
import java.util.UUID

internal data class InputEnvelope(val sessionId: UUID, val lease: GenerationLease, val sequence: Long)

/** Authorizes envelopes from the current viewer only. A transport still owns sending input. */
internal class SessionBroker(private val elapsedMillis: () -> Long = SystemClock::elapsedRealtime) {
    private data class Active(val proof: DisplayProof, val expiresAt: Long, val lastInput: Long = 0)
    private var active: Active? = null

    @Synchronized
    fun bind(proof: DisplayProof, ttlMillis: Long) {
        require(ttlMillis in 1..MAX_LEASE_MILLIS)
        active = Active(proof, Math.addExact(elapsedMillis(), ttlMillis))
    }

    @Synchronized
    fun revoke() { active = null }

    @Synchronized
    fun isActive(lease: GenerationLease): Boolean = current()?.proof?.lease == lease

    @Synchronized
    fun accept(envelope: InputEnvelope): Boolean {
        val current = current() ?: return false
        if (envelope.sessionId != current.proof.sessionId || envelope.lease != current.proof.lease ||
            envelope.sequence <= current.lastInput) return false
        active = current.copy(lastInput = envelope.sequence)
        return true
    }

    private fun current(): Active? {
        val current = active ?: return null
        if (elapsedMillis() >= current.expiresAt) {
            active = null
            return null
        }
        return current
    }

    private companion object { const val MAX_LEASE_MILLIS = 300_000L }
}
