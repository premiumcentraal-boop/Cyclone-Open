/*
 * Adapted from premiumcentraal-boop/Cyclone @ 1ad783823c79960d9cc09935e8f46253c3823dcc
 * apps/mobile/app/src/main/java/com/cyclone/mobile/runtime/workspaces/ProfileSwitch.kt
 * apps/mobile/app/src/main/java/com/cyclone/mobile/runtime/workspaces/WorkspaceRuntime.kt
 * Proprietary source, owner-authorized reuse. Preserves stage and generation checks.
 * Runtime adapters accept typed requests, with confirmation supplied by the adapter.
 */
package com.cyclone.open.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

internal data class PhoneTarget(val id: String, val kind: RuntimeKind) {
    init {
        require(if (kind == RuntimeKind.HOST) id == HOST_ID else Rules.validId(id))
    }

    companion object {
        val Host = PhoneTarget(HOST_ID, RuntimeKind.HOST)
    }
}

internal data class GenerationLease(val target: PhoneTarget, val generation: Long) {
    init {
        require(generation >= 0)
    }
}

internal enum class SwitchStage { PREFLIGHT, PREPARE, CONFIRM }

internal enum class SwitchFailure {
    NOT_IMPLEMENTED, WRONG_TARGET, STALE_GENERATION, REQUEST_CONFLICT, DISPLAY_UNVERIFIED, TRANSPORT_UNVERIFIED, TIMEOUT, INTERRUPTED
}

/** Emitted by a verified viewer transport after the first frame and input path agree. */
internal data class DisplayProof(val lease: GenerationLease, val sessionId: UUID, val firstFrameSequence: Long) {
    init { require(lease.target.kind != RuntimeKind.HOST && firstFrameSequence > 0) }
}

internal sealed interface RuntimeStepResult {
    data class Verified(val lease: GenerationLease, val display: DisplayProof? = null) : RuntimeStepResult
    data class Rejected(val reason: SwitchFailure) : RuntimeStepResult
}

internal data class SwitchOperation(val lease: GenerationLease, val stage: SwitchStage)

internal data class SwitchRequest(val id: UUID, val target: PhoneTarget, val expectedGeneration: Long) {
    init { require(expectedGeneration >= 0) }
}

internal data class SwitchState(
    val generation: Long = 0,
    val active: GenerationLease = GenerationLease(PhoneTarget.Host, 0),
    val pending: SwitchOperation? = null,
    val lastFailure: SwitchFailure? = null,
    val lastRequest: SwitchRequest? = null
) {
    init {
        require(active.generation <= generation)
        if (pending != null) {
            require(pending.lease.generation == generation && generation > active.generation)
            require(lastFailure == null)
        }
        if (lastRequest != null) {
            require(lastRequest.expectedGeneration == generation - 1)
            require(pending == null || pending.lease.target == lastRequest.target)
            require(pending != null || lastFailure != null || active == GenerationLease(lastRequest.target, generation))
        }
    }
}

internal interface SwitchJournal {
    fun read(): SwitchState
    fun write(state: SwitchState)
}

internal class ProfileSwitchCoordinator(
    private val journal: SwitchJournal,
    private val runtimeFor: (RuntimeKind) -> PhoneRuntime = RuntimeRouter::resolve,
    private val deadlineMillis: Long = 5_000,
    private val sessions: SessionBroker = SessionBroker()
) {
    private val mutex = Mutex()

    suspend fun recover(): SwitchState = mutex.withLock { recoverLocked() }

    suspend fun switchTo(target: PhoneTarget): RuntimeStepResult = mutex.withLock {
        val previous = recoverLocked()
        switchLocked(previous, SwitchRequest(UUID.randomUUID(), target, previous.generation))
    }

    suspend fun submit(request: SwitchRequest): RuntimeStepResult = mutex.withLock {
        val previous = recoverLocked()
        val saved = previous.lastRequest
        when {
            saved?.id == request.id && saved != request -> RuntimeStepResult.Rejected(SwitchFailure.REQUEST_CONFLICT)
            saved == request -> previous.lastFailure?.let { RuntimeStepResult.Rejected(it) }
                ?: RuntimeStepResult.Verified(previous.active, sessions.displayFor(previous.active))
            previous.generation != request.expectedGeneration -> RuntimeStepResult.Rejected(SwitchFailure.STALE_GENERATION)
            else -> switchLocked(previous, request)
        }
    }

    private suspend fun switchLocked(previous: SwitchState, request: SwitchRequest): RuntimeStepResult {
        if (request.target != PhoneTarget.Host && sessions.isHostEscapePending()) {
            return RuntimeStepResult.Rejected(SwitchFailure.INTERRUPTED)
        }
        val generation = Math.addExact(previous.generation, 1)
        val lease = GenerationLease(request.target, generation)
        val runtime = runtimeFor(request.target.kind)
        val reserved = previous.copy(generation = generation, lastFailure = null, lastRequest = null)
        sessions.revoke()
        val result = withTimeoutOrNull(deadlineMillis) { execute(reserved, lease, runtime, request) }
            ?: RuntimeStepResult.Rejected(SwitchFailure.TIMEOUT)
        val completed = when (result) {
            is RuntimeStepResult.Verified -> reserved.copy(active = result.lease)
            is RuntimeStepResult.Rejected -> reserved.copy(active = safeHost(reserved), lastFailure = result.reason)
        }
        journal.write(completed.copy(lastRequest = request))
        if (result is RuntimeStepResult.Verified) {
            val display = result.display
            if (display != null && !sessions.bind(display, ttlMillis = 60_000)) {
                recoverLocked()
                return RuntimeStepResult.Rejected(SwitchFailure.INTERRUPTED)
            }
            if (request.target == PhoneTarget.Host) sessions.confirmHost()
        }
        return result
    }

    fun beginHostEscape() = sessions.requestHostEscape()

    suspend fun accepts(lease: GenerationLease): Boolean = mutex.withLock {
        val state = journal.read()
        state.pending == null && state.active == lease &&
            (lease.target.kind == RuntimeKind.HOST || sessions.isActive(lease))
    }

    suspend fun acceptsInput(envelope: InputEnvelope): Boolean = mutex.withLock { acceptsInputLocked(envelope) }

    suspend fun routePointer(pointer: ViewerPointer, geometry: ViewerGeometry, enqueue: (RoutedPointer) -> Unit): Boolean = mutex.withLock {
        val point = geometry.toGuest(pointer.x, pointer.y) ?: return@withLock false
        if (!currentInputLease(pointer.envelope)) return@withLock false
        sessions.route(pointer.envelope) { enqueue(RoutedPointer(pointer.envelope, pointer.pointerId, pointer.action, point)) }
    }

    private fun acceptsInputLocked(envelope: InputEnvelope): Boolean = currentInputLease(envelope) && sessions.accept(envelope)

    private fun currentInputLease(envelope: InputEnvelope): Boolean {
        val state = journal.read()
        return state.pending == null && state.active == envelope.lease
    }

    /** An old viewer callback cannot revoke a newer committed display. */
    suspend fun disconnect(lease: GenerationLease, sessionId: UUID): Boolean = mutex.withLock {
        val state = journal.read()
        if (state.pending != null || state.active != lease || sessions.displayFor(lease)?.sessionId != sessionId) return@withLock false
        sessions.revoke()
        val generation = Math.addExact(state.generation, 1)
        journal.write(SwitchState(generation, GenerationLease(PhoneTarget.Host, generation), lastFailure = SwitchFailure.INTERRUPTED))
        true
    }

    private fun safeHost(state: SwitchState): GenerationLease = if (state.active.target == PhoneTarget.Host) {
        state.active
    } else GenerationLease(PhoneTarget.Host, state.generation)

    private fun recoverLocked(): SwitchState {
        val state = journal.read()
        val current = state.active.target.kind == RuntimeKind.HOST || sessions.isActive(state.active)
        if (state.pending == null && current) return state
        sessions.revoke()
        return state.copy(active = safeHost(state), pending = null, lastFailure = SwitchFailure.INTERRUPTED).also(journal::write)
    }

    private suspend fun execute(
        reserved: SwitchState,
        lease: GenerationLease,
        runtime: PhoneRuntime,
        request: SwitchRequest
    ): RuntimeStepResult {
        for (stage in SwitchStage.entries) {
            journal.write(reserved.copy(pending = SwitchOperation(lease, stage), lastRequest = request))
            when (val result = runtime.step(stage, lease)) {
                is RuntimeStepResult.Rejected -> return result
                is RuntimeStepResult.Verified -> {
                    if (result.lease.target != lease.target) return RuntimeStepResult.Rejected(SwitchFailure.WRONG_TARGET)
                    if (result.lease.generation != lease.generation) return RuntimeStepResult.Rejected(SwitchFailure.STALE_GENERATION)
                    if (stage == SwitchStage.CONFIRM) {
                        if (lease.target.kind == RuntimeKind.HOST) return RuntimeStepResult.Verified(lease)
                        if (result.display?.lease != lease) return RuntimeStepResult.Rejected(SwitchFailure.DISPLAY_UNVERIFIED)
                        return result
                    }
                }
            }
        }
        error("The switch must end with a confirmation stage.")
    }
}
