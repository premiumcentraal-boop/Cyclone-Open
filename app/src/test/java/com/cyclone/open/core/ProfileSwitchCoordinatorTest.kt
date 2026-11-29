package com.cyclone.open.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.UUID

class ProfileSwitchCoordinatorTest {
    private val host = GenerationLease(PhoneTarget.Host, 0)
    private val local = PhoneTarget(UUID.randomUUID().toString(), RuntimeKind.LOCAL_VM)

    @Test
    fun confirmationPublishesNewLeaseAndInvalidatesOldOne() = runBlocking {
        val journal = MemoryJournal()
        val observed = mutableListOf<SwitchStage>()
        val expected = GenerationLease(local, 1)
        val frame = DisplayProof(expected, UUID.randomUUID(), 1)
        val controller = ProfileSwitchCoordinator(journal, runtimeFor = { testRuntime { stage, lease ->
            assertEquals(SwitchOperation(lease, stage), journal.read().pending)
            assertEquals(host, journal.read().active)
            observed += stage
            RuntimeStepResult.Verified(lease, frame.takeIf { stage == SwitchStage.CONFIRM })
        } }, sessions = SessionBroker { 1 })
        assertEquals(RuntimeStepResult.Verified(expected, frame), controller.switchTo(local))
        assertEquals(SwitchStage.entries, observed)
        assertTrue(controller.accepts(expected))
        assertFalse(controller.accepts(host))
        assertFalse(controller.acceptsInput(InputEnvelope(frame.sessionId, host, 1)))
        assertTrue(controller.acceptsInput(InputEnvelope(frame.sessionId, expected, 1)))
        assertFalse(controller.acceptsInput(InputEnvelope(frame.sessionId, expected, 1)))
        val reopened = ProfileSwitchCoordinator(journal)
        assertFalse(reopened.accepts(expected))
        assertEquals(PhoneTarget.Host, reopened.recover().active.target)
    }

    @Test
    fun transportAcknowledgementAloneCannotActivateGuest() = runBlocking {
        val controller = ProfileSwitchCoordinator(MemoryJournal(), runtimeFor = { testRuntime { _, lease ->
            RuntimeStepResult.Verified(lease)
        } })
        assertEquals(RuntimeStepResult.Rejected(SwitchFailure.DISPLAY_UNVERIFIED), controller.switchTo(local))
        assertTrue(controller.accepts(host))
    }

    @Test
    fun hostEscapeRevokesInputBeforeAnInFlightGuestIsReleased() = runBlocking {
        val journal = MemoryJournal()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val sessions = SessionBroker { 1 }
        val controller = ProfileSwitchCoordinator(journal, runtimeFor = { kind ->
            if (kind == RuntimeKind.HOST) HostRuntime else testRuntime { stage, lease ->
                if (stage == SwitchStage.CONFIRM) {
                    entered.complete(Unit)
                    release.await()
                    RuntimeStepResult.Verified(lease, DisplayProof(lease, UUID.randomUUID(), 1))
                } else RuntimeStepResult.Verified(lease)
            }
        }, sessions = sessions)
        val request = async { controller.switchTo(local) }
        entered.await()
        controller.beginHostEscape()
        assertTrue(sessions.isHostEscapePending())
        release.complete(Unit)
        assertEquals(RuntimeStepResult.Rejected(SwitchFailure.INTERRUPTED), request.await())
        assertEquals(PhoneTarget.Host, journal.read().active.target)
        controller.switchTo(PhoneTarget.Host)
        assertFalse(sessions.isHostEscapePending())
    }

    @Test
    fun hundredFixtureSwitchesRouteOnlyTheCurrentPointerScope() = runBlocking {
        val other = PhoneTarget(UUID.randomUUID().toString(), RuntimeKind.REMOTE_VM)
        val controller = ProfileSwitchCoordinator(MemoryJournal(), runtimeFor = { testRuntime { stage, lease ->
            RuntimeStepResult.Verified(lease, if (stage == SwitchStage.CONFIRM) DisplayProof(lease, UUID.randomUUID(), 1) else null)
        } }, sessions = SessionBroker { 1 })
        val geometry = ViewerGeometry(300, 100, 100, 200, DisplayRotation.CLOCKWISE_90)
        var previous: DisplayProof? = null
        repeat(100) { index ->
            val target = if (index % 2 == 0) local else other
            val current = (controller.switchTo(target) as RuntimeStepResult.Verified).display!!
            val sample = ViewerPointer(InputEnvelope(current.sessionId, current.lease, 1), 0, PointerAction.DOWN, 150.0, 50.0)
            previous?.let { old ->
                assertFalse(controller.routePointer(sample.copy(envelope = InputEnvelope(old.sessionId, old.lease, 2)), geometry) {
                    error("The previous target received a pointer")
                })
            }
            assertFalse(controller.routePointer(sample.copy(x = 10.0), geometry) { error("Letterbox received a pointer") })
            assertTrue(controller.routePointer(sample, geometry) { received ->
                assertEquals(target, received.envelope.lease.target)
                assertEquals(GuestPoint(50, 100), received.point)
            })
            assertFalse(controller.routePointer(sample, geometry) { error("Replayed pointer was accepted") })
            previous = current
        }
    }

    @Test
    fun staleDisconnectCannotRevokeNewViewerButCurrentDisconnectRestoresHost() = runBlocking {
        val journal = MemoryJournal()
        val controller = ProfileSwitchCoordinator(journal, runtimeFor = { testRuntime { stage, lease ->
            RuntimeStepResult.Verified(lease, if (stage == SwitchStage.CONFIRM) DisplayProof(lease, UUID.randomUUID(), 1) else null)
        } }, sessions = SessionBroker { 1 })
        val first = (controller.switchTo(local) as RuntimeStepResult.Verified).display!!
        val second = (controller.switchTo(local) as RuntimeStepResult.Verified).display!!
        assertFalse(controller.disconnect(first.lease, first.sessionId))
        assertTrue(controller.acceptsInput(InputEnvelope(second.sessionId, second.lease, 1)))
        assertTrue(controller.disconnect(second.lease, second.sessionId))
        assertFalse(controller.acceptsInput(InputEnvelope(second.sessionId, second.lease, 2)))
        assertEquals(PhoneTarget.Host, journal.read().active.target)
    }

    @Test
    fun inputExpiresAndRejectsOtherSessionIdentifiers() = runBlocking {
        val expected = GenerationLease(local, 1)
        val frame = DisplayProof(expected, UUID.randomUUID(), 1)
        var elapsed = 100L
        val controller = ProfileSwitchCoordinator(MemoryJournal(), runtimeFor = { testRuntime { stage, lease ->
            RuntimeStepResult.Verified(lease, frame.takeIf { stage == SwitchStage.CONFIRM })
        } }, sessions = SessionBroker { elapsed })
        controller.switchTo(local)
        assertFalse(controller.acceptsInput(InputEnvelope(UUID.randomUUID(), expected, 1)))
        elapsed += 60_000
        assertFalse(controller.acceptsInput(InputEnvelope(frame.sessionId, expected, 1)))
        assertEquals(PhoneTarget.Host, controller.recover().active.target)
    }

    @Test
    fun staleOrWrongConfirmationKeepsPreviousLease() = runBlocking {
        for ((reason, response) in listOf(
            SwitchFailure.WRONG_TARGET to GenerationLease(PhoneTarget.Host, 1),
            SwitchFailure.STALE_GENERATION to GenerationLease(local, 0)
        )) {
            val journal = MemoryJournal()
            val controller = ProfileSwitchCoordinator(journal, runtimeFor = { testRuntime { stage, lease ->
                RuntimeStepResult.Verified(if (stage == SwitchStage.CONFIRM) response else lease)
            } })
            assertEquals(RuntimeStepResult.Rejected(reason), controller.switchTo(local))
            assertEquals(reason, journal.read().lastFailure)
            assertTrue(controller.accepts(host))
            assertFalse(controller.accepts(GenerationLease(local, 1)))
        }
    }

    @Test
    fun timeoutClearsPendingAndNextOperationUsesANewGeneration() = runBlocking {
        val journal = MemoryJournal()
        val controller = ProfileSwitchCoordinator(journal, runtimeFor = { kind ->
            if (kind == RuntimeKind.HOST) HostRuntime else testRuntime { _, _ -> awaitCancellation() }
        }, deadlineMillis = 50)
        assertEquals(RuntimeStepResult.Rejected(SwitchFailure.TIMEOUT), controller.switchTo(local))
        assertNull(journal.read().pending)
        assertTrue(controller.accepts(host))
        assertEquals(RuntimeStepResult.Verified(GenerationLease(PhoneTarget.Host, 2)), controller.switchTo(PhoneTarget.Host))
    }

    @Test
    fun productionGuestRuntimesRejectSwitches() = runBlocking {
        val journal = MemoryJournal()
        val controller = ProfileSwitchCoordinator(journal)
        for (kind in listOf(RuntimeKind.LOCAL_VM, RuntimeKind.REMOTE_VM)) {
            val target = PhoneTarget(local.id, kind)
            assertEquals(RuntimeStepResult.Rejected(SwitchFailure.NOT_IMPLEMENTED), controller.switchTo(target))
            assertEquals(RuntimeState.NOT_IMPLEMENTED, UnavailableRuntime(kind).status().state)
            assertTrue(controller.accepts(host))
        }
    }

    @Test
    fun repeatedRequestAndConflictingReuseNeverSendAnotherRuntimeStep() = runBlocking {
        val journal = MemoryJournal()
        val request = SwitchRequest(UUID.randomUUID(), PhoneTarget.Host, 0)
        var steps = 0
        val controller = ProfileSwitchCoordinator(journal, runtimeFor = { testRuntime { _, lease ->
            steps++
            RuntimeStepResult.Verified(lease)
        } })
        val original = controller.submit(request)
        assertEquals(original, controller.submit(request))
        assertEquals(RuntimeStepResult.Rejected(SwitchFailure.REQUEST_CONFLICT), controller.submit(request.copy(target = local)))
        assertEquals(RuntimeStepResult.Rejected(SwitchFailure.STALE_GENERATION), controller.submit(request.copy(id = UUID.randomUUID())))
        assertEquals(3, steps)
    }

    @Test
    fun failedFinalJournalWriteLeavesRequestRecoverableWithoutRepeatingSideEffects() = runBlocking {
        val stable = MemoryJournal()
        val fault = object : SwitchJournal by stable {
            override fun write(state: SwitchState) {
                if (state.pending == null) throw IOException("Injected final publication failure")
                stable.write(state)
            }
        }
        val request = SwitchRequest(UUID.randomUUID(), PhoneTarget.Host, 0)
        val failure = runCatching { ProfileSwitchCoordinator(fault).submit(request) }.exceptionOrNull()
        assertTrue(failure is IOException)
        assertEquals(request, stable.read().lastRequest)
        val recovered = ProfileSwitchCoordinator(stable, runtimeFor = { error("Interrupted requests must not run again") })
        assertEquals(RuntimeStepResult.Rejected(SwitchFailure.INTERRUPTED), recovered.submit(request))
        assertNull(stable.read().pending)
    }

    private class MemoryJournal : SwitchJournal {
        private var state = SwitchState()
        override fun read() = state
        override fun write(state: SwitchState) { this.state = state }
    }

    private fun testRuntime(operation: suspend (SwitchStage, GenerationLease) -> RuntimeStepResult) = object : PhoneRuntime {
        override fun status() = RuntimeStatus(RuntimeState.NOT_IMPLEMENTED, "Test runtime fixture")
        override suspend fun step(stage: SwitchStage, lease: GenerationLease) = operation(stage, lease)
    }
}
