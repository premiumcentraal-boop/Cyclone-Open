package com.cyclone.open.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.UUID

class HardwareViewerContractsTest {
    @Test
    fun eachHardwarePathRequiresItsOwnCurrentEvidence() = runBlocking {
        val now = Instant.parse("2026-11-29T12:00:00Z")
        val instance = UUID.randomUUID()
        for (backend in HardwareBackend.entries) {
            val image = if (backend == HardwareBackend.STOCK_ANDROID) null else "a".repeat(64)
            val scope = HardwareScope(backend, instance, "d".repeat(64), 1, image)
            assertTrue(HardwareQualification(null).read(scope, now).values.all { it == GateStatus.NOT_RUN })
            val fixture = HardwareQualification {
                HardwareObservation(scope, now, "e".repeat(64), mapOf(
                    HardwareFact.BOOT to HardwareValue.OBSERVED_SUPPORTED,
                    HardwareFact.ACCELERATED_GRAPHICS to HardwareValue.OBSERVED_UNSUPPORTED
                ))
            }
            assertEquals(GateStatus.NOT_RUN, fixture.read(scope, now)[HardwareFact.CAMERA])
            assertEquals(GateStatus.UNSUPPORTED, fixture.read(scope, now)[HardwareFact.ACCELERATED_GRAPHICS])
            assertEquals(GateStatus.STALE, fixture.read(scope.copy(generation = 2), now)[HardwareFact.BOOT])
            if (image != null) assertEquals(GateStatus.STALE,
                fixture.read(scope.copy(imageDigest = "b".repeat(64)), now)[HardwareFact.BOOT])
            assertEquals(GateStatus.STALE, fixture.read(scope, now.plusSeconds(86400))[HardwareFact.BOOT])
            assertEquals(GateStatus.SUPPORTED, fixture.read(scope, now)[HardwareFact.BOOT])
        }
    }

    @Test
    fun viewerMapsQuarterTurnsAndRejectsLetterboxTouches() {
        val upright = ViewerGeometry(200, 100, 100, 100, DisplayRotation.ZERO)
        assertNull(upright.toGuest(49.0, 50.0))
        assertEquals(GuestPoint(0, 0), upright.toGuest(50.0, 0.0))
        val rotated = ViewerGeometry(200, 100, 100, 200, DisplayRotation.CLOCKWISE_90)
        assertEquals(GuestPoint(0, 199), rotated.toGuest(0.0, 0.0))
        assertEquals(GuestPoint(50, 100), rotated.toGuest(100.0, 50.0))
        assertNull(rotated.toGuest(Double.NaN, 10.0))
    }

    @Test
    fun peripheralGrantNeedsBothConsentsAndNeverSurvivesAReplacementSession() {
        val broker = SessionBroker { 10 }
        val target = PhoneTarget(UUID.randomUUID().toString(), RuntimeKind.REMOTE_VM)
        val lease = GenerationLease(target, 1)
        val proof = DisplayProof(lease, UUID.randomUUID(), 1)
        broker.bind(proof, 1_000)
        val microphone = PeripheralScope(proof.sessionId, lease, ViewerPeripheral.MICROPHONE)
        assertFalse(broker.updateGrant(microphone, ownerConsented = true, platformGranted = false))
        assertFalse(broker.permits(microphone))
        assertTrue(broker.updateGrant(microphone, ownerConsented = true, platformGranted = true))
        assertTrue(broker.permits(microphone))
        assertFalse(broker.permits(microphone.copy(peripheral = ViewerPeripheral.CAMERA)))
        broker.bind(proof.copy(sessionId = UUID.randomUUID(), lease = lease.copy(generation = 2)), 1_000)
        assertFalse(broker.permits(microphone))
    }
}
