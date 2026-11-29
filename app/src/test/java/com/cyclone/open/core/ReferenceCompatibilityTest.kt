package com.cyclone.open.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class ReferenceCompatibilityTest {
    private val now = Instant.parse("2026-11-29T08:00:00Z")
    private val key = ReferenceKey("fixture-class", 1)
    private val image = ImageRecord(UUID.randomUUID().toString(), "Fixture", 15, "content://fixture/image", "a".repeat(64), 1)
    private val scope = GuestScope(UUID.randomUUID().toString(), image.sha256, RuntimeKind.REMOTE_VM, "b".repeat(64), 7, "fixture")
    private val review = DraftReview(
        scope.instanceId, DraftRequest("Fixture", key, image.id, RuntimeKind.REMOTE_VM, 3072), "c".repeat(64),
        ReferenceDeviceSpec(key, "Fixture-class", DisplayReference(1080, 2400, 90, "https://example.org/display",
            "https://example.org/refresh", LocalDate.of(2026, 11, 29)), SuggestedDraftSettings(420, 3072, 1)), image
    )
    private val measurement = ObservedReferenceMode(scope, "d".repeat(64), 2400, 1080, 90, 4096, now, now.plusSeconds(30))

    @Test
    fun referenceDimensionsAndMemoryStaySeparateFromObservedLimits() {
        assertEquals(ReferenceMatch.NOT_RUN, referenceMatch(review, scope, null, now))
        assertEquals(ReferenceMatch.OBSERVED_MATCH, referenceMatch(review, scope, measurement, now))
        assertEquals(ReferenceMatch.DISPLAY_LIMIT, referenceMatch(review, scope, measurement.copy(widthPx = 2399), now))
        assertEquals(ReferenceMatch.REFRESH_LIMIT, referenceMatch(review, scope, measurement.copy(refreshHz = 60), now))
        assertEquals(ReferenceMatch.MEMORY_LIMIT, referenceMatch(review, scope, measurement.copy(availableMemoryMiB = 3071), now))
    }

    @Test
    fun differentImageGenerationOrExpiryCannotQualifyReference() {
        assertEquals(ReferenceMatch.STALE, referenceMatch(review, scope, measurement, measurement.validUntil))
        assertEquals(ReferenceMatch.STALE, referenceMatch(review, scope.copy(generation = 8), measurement, now))
        val changed = scope.copy(imageDigest = "f".repeat(64))
        assertEquals(ReferenceMatch.STALE, referenceMatch(review, changed, measurement.copy(scope = changed), now))
    }
}
