package com.cyclone.open.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.util.UUID

class NodeSwitchGateTest {
    private val now = Instant.parse("2026-11-29T08:00:00Z")
    private val scope = NodeScope(UUID.randomUUID(), UUID.randomUUID(), "b".repeat(64))
    private val target = PhoneTarget(UUID.randomUUID().toString(), RuntimeKind.REMOTE_VM)
    private val other = PhoneTarget(UUID.randomUUID().toString(), RuntimeKind.REMOTE_VM)
    private val access = NodeAccess(scope, setOf(target), now.plusSeconds(30))
    private val volume = NodeVolume(UUID.randomUUID(), "a".repeat(64))

    @Test
    fun authenticatedClientReceiptsAreOrderedAndBoundToTheNodeAssignedVolume() = runBlocking {
        val called = mutableListOf<SwitchStage>()
        val gate = NodeSwitchGate(scope, mapOf(target to volume), NodeSwitchDriver { request, assigned ->
            assertEquals(volume, assigned)
            called += request.stage
            when (request.stage) {
                SwitchStage.PREFLIGHT -> NodeSwitchReply(request, NodeSwitchOutcome.PREFLIGHTED)
                SwitchStage.PREPARE -> NodeSwitchReply(request, NodeSwitchOutcome.PREPARED)
                SwitchStage.CONFIRM -> NodeSwitchReply(request, NodeSwitchOutcome.DISPLAY_ATTACHED, DisplayProof(request.lease, UUID.randomUUID(), 1))
            }
        }) { now }
        val client = RemoteVmRuntime(scope) { gate.exchange(access, it) }
        val lease = GenerationLease(target, 2)
        assertEquals(RuntimeStepResult.Rejected(SwitchFailure.TRANSPORT_UNVERIFIED), client.step(SwitchStage.PREPARE, lease))
        for (stage in SwitchStage.entries) {
            val first = client.step(stage, lease)
            assertTrue(first is RuntimeStepResult.Verified)
            assertEquals(first, client.step(stage, lease))
        }
        assertEquals(SwitchStage.entries, called)
        assertEquals(RuntimeStepResult.Rejected(SwitchFailure.TRANSPORT_UNVERIFIED), client.step(SwitchStage.PREFLIGHT, lease.copy(generation = 1)))
    }

    @Test
    fun rejectsExpiredForeignUnassignedAndForgedRequestsBeforeDriver() = runBlocking {
        val gate = NodeSwitchGate(scope, mapOf(target to volume), NodeSwitchDriver { _, _ -> error("Must not run") }) { now }
        val request = NodeSwitchRequest.forStage(scope, GenerationLease(target, 0), SwitchStage.PREFLIGHT)
        for ((credential, input) in listOf(
            access.copy(expiresAt = now) to request,
            access.copy(scope = scope.copy(tenant = UUID.randomUUID())) to request,
            access to request.copy(requestId = UUID.randomUUID()),
            access to NodeSwitchRequest.forStage(scope, GenerationLease(other, 0), SwitchStage.PREFLIGHT)
        )) assertTrue(runCatching { gate.exchange(credential, input) }.exceptionOrNull() is IOException)
    }

    @Test
    fun lostDriverResponseIsNeverReissuedUnderTheSameGeneration() = runBlocking {
        var count = 0
        val gate = NodeSwitchGate(scope, mapOf(target to volume), NodeSwitchDriver { _, _ ->
            count++
            throw IOException("Fixture transport loss")
        }) { now }
        val request = NodeSwitchRequest.forStage(scope, GenerationLease(target, 1), SwitchStage.PREFLIGHT)
        assertTrue(runCatching { gate.exchange(access, request) }.exceptionOrNull() is IOException)
        assertEquals(NodeSwitchOutcome.UNAVAILABLE, gate.exchange(access, request).outcome)
        assertEquals(1, count)
        assertTrue(runCatching { gate.exchange(access, NodeSwitchRequest.forStage(scope, request.lease, SwitchStage.PREPARE)) }.exceptionOrNull() is IOException)
    }
}
