package com.cyclone.open.core

import java.io.IOException
import java.util.UUID

internal data class NodeScope(val tenant: UUID, val node: UUID, val backendDigest: String) {
    init { require(Rules.digest(backendDigest) == backendDigest) }
}

internal data class NodeSwitchRequest(
    val scope: NodeScope,
    val lease: GenerationLease,
    val stage: SwitchStage,
    val requestId: UUID
) {
    companion object {
        fun forStage(scope: NodeScope, lease: GenerationLease, stage: SwitchStage): NodeSwitchRequest {
            val idempotency = "${scope.tenant}/${scope.node}/${scope.backendDigest}/${lease.target.id}/${lease.generation}/$stage"
            return NodeSwitchRequest(scope, lease, stage, UUID.nameUUIDFromBytes(idempotency.toByteArray(Charsets.UTF_8)))
        }
    }
}

internal enum class NodeSwitchOutcome { PREFLIGHTED, PREPARED, DISPLAY_ATTACHED, UNAVAILABLE }

internal data class NodeSwitchReply(
    val request: NodeSwitchRequest,
    val outcome: NodeSwitchOutcome,
    val display: DisplayProof? = null
)

/** A production channel must enforce TLS peer and tenant authorization on every request. */
internal fun interface AuthorizedNodeChannel {
    suspend fun exchange(request: NodeSwitchRequest): NodeSwitchReply
}

/** Contract for a separately paired Cuttlefish node. The default app router has no channel configured. */
internal class RemoteVmRuntime(
    private val scope: NodeScope,
    private val channel: AuthorizedNodeChannel
) : PhoneRuntime {
    override fun status() = RuntimeStatus(RuntimeState.NOT_IMPLEMENTED, "Cuttlefish node contract · Guest qualification pending")

    override suspend fun step(stage: SwitchStage, lease: GenerationLease): RuntimeStepResult {
        if (lease.target.kind != RuntimeKind.REMOTE_VM) return RuntimeStepResult.Rejected(SwitchFailure.WRONG_TARGET)
        val request = NodeSwitchRequest.forStage(scope, lease, stage)
        val reply = try { channel.exchange(request) } catch (_: IOException) {
            return RuntimeStepResult.Rejected(SwitchFailure.TRANSPORT_UNVERIFIED)
        }
        if (reply.request.scope != scope || reply.request.lease.target != lease.target) {
            return RuntimeStepResult.Rejected(SwitchFailure.WRONG_TARGET)
        }
        if (reply.request.lease.generation != lease.generation) return RuntimeStepResult.Rejected(SwitchFailure.STALE_GENERATION)
        if (reply.request != request) return RuntimeStepResult.Rejected(SwitchFailure.TRANSPORT_UNVERIFIED)
        if (reply.outcome == NodeSwitchOutcome.UNAVAILABLE) return RuntimeStepResult.Rejected(SwitchFailure.NOT_IMPLEMENTED)
        val expected = when (stage) {
            SwitchStage.PREFLIGHT -> NodeSwitchOutcome.PREFLIGHTED
            SwitchStage.PREPARE -> NodeSwitchOutcome.PREPARED
            SwitchStage.CONFIRM -> NodeSwitchOutcome.DISPLAY_ATTACHED
        }
        if (reply.outcome != expected) return RuntimeStepResult.Rejected(SwitchFailure.TRANSPORT_UNVERIFIED)
        if (stage == SwitchStage.CONFIRM && reply.display?.lease != lease) {
            return RuntimeStepResult.Rejected(SwitchFailure.DISPLAY_UNVERIFIED)
        }
        return RuntimeStepResult.Verified(lease, reply.display.takeIf { stage == SwitchStage.CONFIRM })
    }
}
