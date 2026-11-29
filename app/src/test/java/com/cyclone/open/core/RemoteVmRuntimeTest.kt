package com.cyclone.open.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.util.UUID

class RemoteVmRuntimeTest {
    private val scope = NodeScope(UUID.randomUUID(), UUID.randomUUID(), "a".repeat(64))
    private val lease = GenerationLease(PhoneTarget(UUID.randomUUID().toString(), RuntimeKind.REMOTE_VM), 3)

    @Test
    fun repeatedScopeUsesSameIdempotencyAndDifferentStageUsesDifferentKey() = runBlocking {
        val observed = mutableListOf<NodeSwitchRequest>()
        val runtime = RemoteVmRuntime(scope) { request ->
            observed += request
            NodeSwitchReply(request, if (request.stage == SwitchStage.PREPARE) NodeSwitchOutcome.PREPARED else NodeSwitchOutcome.PREFLIGHTED)
        }
        assertEquals(RuntimeStepResult.Verified(lease), runtime.step(SwitchStage.PREFLIGHT, lease))
        runtime.step(SwitchStage.PREFLIGHT, lease)
        runtime.step(SwitchStage.PREPARE, lease)
        assertEquals(observed[0].requestId, observed[1].requestId)
        assertNotEquals(observed[0].requestId, observed[2].requestId)
    }

    @Test
    fun rejectsOtherTenantAndWrongGenerationBeforeDisplayProof() = runBlocking {
        val wrongTenant = RemoteVmRuntime(scope) { request ->
            NodeSwitchReply(request.copy(scope = scope.copy(tenant = UUID.randomUUID())), NodeSwitchOutcome.DISPLAY_ATTACHED)
        }
        assertEquals(RuntimeStepResult.Rejected(SwitchFailure.WRONG_TARGET), wrongTenant.step(SwitchStage.CONFIRM, lease))
        val stale = RemoteVmRuntime(scope) { request ->
            NodeSwitchReply(request.copy(lease = lease.copy(generation = 2)), NodeSwitchOutcome.DISPLAY_ATTACHED)
        }
        assertEquals(RuntimeStepResult.Rejected(SwitchFailure.STALE_GENERATION), stale.step(SwitchStage.CONFIRM, lease))
        val noFrame = RemoteVmRuntime(scope) { NodeSwitchReply(it, NodeSwitchOutcome.DISPLAY_ATTACHED) }
        assertEquals(RuntimeStepResult.Rejected(SwitchFailure.DISPLAY_UNVERIFIED), noFrame.step(SwitchStage.CONFIRM, lease))
    }
}
