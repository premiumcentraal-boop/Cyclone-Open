package com.cyclone.open.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.Instant
import java.util.UUID

/** The authenticated node transport supplies access after checking the credential. */
internal data class NodeAccess(val scope: NodeScope, val targets: Set<PhoneTarget>, val expiresAt: Instant)

internal data class NodeVolume(val id: UUID, val imageDigest: String) {
    init { require(Rules.digest(imageDigest) == imageDigest) }
}

/** Runs only the typed stage on the node-owned volume. An operator supplies the actual backend. */
internal fun interface NodeSwitchDriver {
    suspend fun perform(request: NodeSwitchRequest, volume: NodeVolume): NodeSwitchReply
}

internal class NodeSwitchGate(
    private val scope: NodeScope,
    volumes: Map<PhoneTarget, NodeVolume>,
    private val driver: NodeSwitchDriver,
    private val now: () -> Instant = Instant::now
) {
    private data class Placement(val volume: NodeVolume) {
        val lock = Mutex()
        var generation = -1L
        val receipts = mutableMapOf<SwitchStage, NodeSwitchReply>()
    }

    private val placements = volumes.mapValues { Placement(it.value) }

    init {
        require(volumes.keys.all { it.kind == RuntimeKind.REMOTE_VM })
        require(volumes.values.map { it.id }.toSet().size == volumes.size)
    }

    suspend fun exchange(access: NodeAccess, request: NodeSwitchRequest): NodeSwitchReply {
        val target = request.lease.target
        val placement = placements[target] ?: throw IOException("Node target is not assigned.")
        if (request.scope != scope || access.scope != scope || target !in access.targets ||
            request != NodeSwitchRequest.forStage(scope, request.lease, request.stage)) {
            throw IOException("Node request is outside the authorized scope.")
        }
        return placement.lock.withLock {
            if (!now().isBefore(access.expiresAt)) throw IOException("Node access expired.")
            val generation = request.lease.generation
            if (generation < placement.generation) throw IOException("Node request generation is stale.")
            if (generation > placement.generation) {
                if (request.stage != SwitchStage.PREFLIGHT) throw IOException("Node generation needs preflight.")
                placement.generation = generation
                placement.receipts.clear()
            }
            placement.receipts[request.stage]?.let { return@withLock it }
            if (request.stage.ordinal != placement.receipts.size ||
                placement.receipts.values.any { it.outcome == NodeSwitchOutcome.UNAVAILABLE }) {
                throw IOException("Node stages must complete in order.")
            }
            // If transport or publication is interrupted, the caller needs fresh preflight.
            placement.receipts[request.stage] = NodeSwitchReply(request, NodeSwitchOutcome.UNAVAILABLE)
            val reply = driver.perform(request, placement.volume)
            if (!validReply(request, reply)) throw IOException("Node driver reply is outside the admitted stage.")
            placement.receipts[request.stage] = reply
            reply
        }
    }

    private fun validReply(request: NodeSwitchRequest, reply: NodeSwitchReply): Boolean {
        if (reply.request != request) return false
        if (reply.outcome == NodeSwitchOutcome.UNAVAILABLE) return reply.display == null
        return when (request.stage) {
            SwitchStage.PREFLIGHT -> reply.outcome == NodeSwitchOutcome.PREFLIGHTED && reply.display == null
            SwitchStage.PREPARE -> reply.outcome == NodeSwitchOutcome.PREPARED && reply.display == null
            SwitchStage.CONFIRM -> reply.outcome == NodeSwitchOutcome.DISPLAY_ATTACHED && reply.display?.lease == request.lease
        }
    }
}
