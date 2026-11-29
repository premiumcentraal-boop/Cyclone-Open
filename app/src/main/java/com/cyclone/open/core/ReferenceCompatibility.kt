package com.cyclone.open.core

import java.time.Instant

internal enum class ReferenceMatch { NOT_RUN, STALE, DISPLAY_LIMIT, REFRESH_LIMIT, MEMORY_LIMIT, OBSERVED_MATCH }

/** A measured mode includes its resolution and refresh rate in the same observation. */
internal data class ObservedReferenceMode(
    val scope: GuestScope,
    val evidenceDigest: String,
    val widthPx: Int,
    val heightPx: Int,
    val refreshHz: Int,
    val availableMemoryMiB: Int,
    val observedAt: Instant,
    val validUntil: Instant
) {
    init {
        require(Rules.digest(evidenceDigest) == evidenceDigest && validUntil.isAfter(observedAt))
        require(widthPx > 0 && heightPx > 0 && refreshHz > 0 && availableMemoryMiB >= 0)
    }
}

internal fun referenceMatch(review: DraftReview, activeScope: GuestScope?, mode: ObservedReferenceMode?, at: Instant): ReferenceMatch {
    if (activeScope == null || mode == null) return ReferenceMatch.NOT_RUN
    if (mode.scope != activeScope || activeScope.imageDigest != review.image.sha256 ||
        activeScope.backend != review.request.backend || activeScope.instanceId != review.instanceId ||
        at.isBefore(mode.observedAt) || !at.isBefore(mode.validUntil)) return ReferenceMatch.STALE

    val reference = review.reference.display
    return when {
        minOf(mode.widthPx, mode.heightPx) < reference.widthPx || maxOf(mode.widthPx, mode.heightPx) < reference.heightPx -> ReferenceMatch.DISPLAY_LIMIT
        mode.refreshHz < reference.maxRefreshHz -> ReferenceMatch.REFRESH_LIMIT
        mode.availableMemoryMiB < review.request.memoryMiB -> ReferenceMatch.MEMORY_LIMIT
        else -> ReferenceMatch.OBSERVED_MATCH
    }
}
