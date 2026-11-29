package com.cyclone.open.core

import android.os.SystemClock
import java.util.UUID

internal data class InputEnvelope(val sessionId: UUID, val lease: GenerationLease, val sequence: Long)
internal enum class ViewerPeripheral { AUDIO, CAMERA, MICROPHONE, LOCATION, CLIPBOARD }
internal data class PeripheralScope(val sessionId: UUID, val lease: GenerationLease, val peripheral: ViewerPeripheral)

/** Authorizes envelopes from the current viewer only. A transport still owns sending input. */
internal class SessionBroker(private val elapsedMillis: () -> Long = SystemClock::elapsedRealtime) {
    private data class Active(
        val proof: DisplayProof, val expiresAt: Long, val lastInput: Long = 0,
        val grants: Set<ViewerPeripheral> = emptySet()
    )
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
    fun displayFor(lease: GenerationLease): DisplayProof? = current()?.proof?.takeIf { it.lease == lease }

    @Synchronized
    fun accept(envelope: InputEnvelope): Boolean {
        val current = current() ?: return false
        if (envelope.sessionId != current.proof.sessionId || envelope.lease != current.proof.lease ||
            envelope.sequence <= current.lastInput) return false
        active = current.copy(lastInput = envelope.sequence)
        return true
    }

    @Synchronized
    fun updateGrant(scope: PeripheralScope, ownerConsented: Boolean, platformGranted: Boolean): Boolean {
        val current = scoped(scope) ?: return false
        val allowed = ownerConsented && platformGranted
        active = current.copy(grants = if (allowed) current.grants + scope.peripheral else current.grants - scope.peripheral)
        return allowed
    }

    @Synchronized
    fun permits(scope: PeripheralScope): Boolean = scoped(scope)?.grants?.contains(scope.peripheral) == true

    private fun scoped(scope: PeripheralScope): Active? = current()?.takeIf {
        it.proof.sessionId == scope.sessionId && it.proof.lease == scope.lease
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
