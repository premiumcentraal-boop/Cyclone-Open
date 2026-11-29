package com.cyclone.open.core

import java.time.Duration
import java.time.Instant
import java.util.UUID

internal enum class HardwareBackend { PIXEL_AVF, CUTTLEFISH, STOCK_ANDROID }
internal enum class HardwareFact { BOOT, FRAME_INPUT, ACCELERATED_GRAPHICS, ENCODE, DECODE, AUDIO, CAMERA, MIC, LOCATION }
internal enum class HardwareValue { OBSERVED_SUPPORTED, OBSERVED_UNSUPPORTED }

internal data class HardwareScope(
    val backend: HardwareBackend, val instance: UUID, val buildDigest: String, val generation: Long, val imageDigest: String?
) {
    init {
        require(Rules.digest(buildDigest) == buildDigest && generation >= 0)
        if (backend == HardwareBackend.STOCK_ANDROID) require(imageDigest == null)
        else require(imageDigest != null && Rules.digest(imageDigest) == imageDigest)
    }
}

internal data class HardwareObservation(
    val scope: HardwareScope,
    val capturedAt: Instant,
    val evidenceDigest: String,
    val facts: Map<HardwareFact, HardwareValue>
) {
    init { require(Rules.digest(evidenceDigest) == evidenceDigest && facts.isNotEmpty()) }
}

/** Only an authorized lab or backend supplies observations; production has no attached observer. */
internal fun interface HardwareObserver {
    suspend fun observe(scope: HardwareScope): HardwareObservation?
}

internal class HardwareQualification(private val observer: HardwareObserver?) {
    suspend fun read(scope: HardwareScope, now: Instant): Map<HardwareFact, GateStatus> {
        val observation = observer?.observe(scope)
        return HardwareFact.entries.associateWith { fact ->
            val value = observation?.facts?.get(fact) ?: return@associateWith GateStatus.NOT_RUN
            if (observation.scope != scope || observation.capturedAt > now ||
                Duration.between(observation.capturedAt, now) >= Duration.ofHours(24)) return@associateWith GateStatus.STALE
            when (value) {
                HardwareValue.OBSERVED_SUPPORTED -> GateStatus.SUPPORTED
                HardwareValue.OBSERVED_UNSUPPORTED -> GateStatus.UNSUPPORTED
            }
        }
    }
}
