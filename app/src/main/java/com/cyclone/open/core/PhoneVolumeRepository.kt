/*
 * Adapted from premiumcentraal-boop/cyclone-cloak-forge @ 5113af4a84a6607b067b08566431c304c74f1776
 * app/src/main/java/com/cyclonecloak/app/data/ProfileRepository.kt
 * app/src/main/java/com/cyclonecloak/app/CycloneCloakApplication.kt
 * Owner-authorized reuse. The source revision does not include a license file.
 * Replaces Room reservations with durable markers around the existing AtomicFile registry.
 */
package com.cyclone.open.core

import android.content.Context
import android.system.Os
import android.util.Log
import java.io.File
import java.io.IOException
import java.util.UUID

internal data class VolumeRecovery(val retained: Int = 0, val cleared: Int = 0, val deferred: Int = 0) {
    val hasWork: Boolean get() = retained + cleared + deferred > 0
}

private enum class RecoveryResult { RETAINED, CLEARED, DEFERRED }

internal class PhoneVolumeRepository(
    private val store: RegistryStore,
    private val storage: ProfileStorage,
    private val journal: PhoneVolumeJournal
) {
    constructor(context: Context, store: RegistryStore) : this(
        store,
        ProfileStorage(context),
        PhoneVolumeJournal(File(context.noBackupFilesDir, "phone-volume-pending"))
    )

    fun open(report: (VolumeRecovery) -> Unit = {}): Registry = synchronized(store) {
        var registry = store.read()
        report(recoverPending(registry))
        for (phone in registry.phones.filterNot { it.volumePrepared }) {
            registry = provision(UUID.fromString(phone.id), registry)
        }
        registry
    }

    fun reviewDraft(catalog: ReferenceCatalog, request: DraftRequest): DraftReview =
        DraftReviews.prepare(store.read(), catalog, request)

    fun publishDraft(
        catalog: ReferenceCatalog, approved: DraftReview, stage: (DraftStage) -> Unit = {}
    ): Registry = synchronized(store) {
        stage(DraftStage.VALIDATING_APPROVAL)
        val current = store.read()
        val id = UUID.fromString(approved.instanceId)
        val existing = current.phones.firstOrNull { it.id == approved.instanceId }
        if (existing != null) {
            val request = approved.request
            if (existing.reference != request.reference || existing.imageId != request.imageId ||
                existing.runtime != request.backend || existing.memoryMiB != request.memoryMiB) {
                throw DraftReviewException("This approval does not match the saved draft. Review again.")
            }
            if (!existing.volumePrepared || !storage.isPrepared(id)) {
                throw DraftReviewException("The saved draft has unavailable profile storage. Reload the registry.")
            }
            recoverPending(current)
            return@synchronized current
        }
        val request = DraftReviews.confirm(current, catalog, approved)
        recoverPending(current)
        if (storage.isPrepared(id)) throw DraftReviewException("This approval's profile storage has been retained. Start a new draft.")
        val proposed = Rules.addPhone(
            current, request.name, request.imageId, request.backend, request.memoryMiB, request.reference, approved.instanceId
        )
        provision(id, proposed, stage)
    }

    private fun provision(id: UUID, proposed: Registry, stage: (DraftStage) -> Unit = {}): Registry {
        stage(DraftStage.PREPARING_VOLUME)
        journal.begin(id)
        val committed = try {
            if (!storage.isPrepared(id)) storage.prepare(id)
            stage(DraftStage.PUBLISHING_DRAFT)
            val updated = proposed.copy(phones = proposed.phones.map { phone ->
                if (phone.id == id.toString()) phone.copy(volumePrepared = true) else phone
            })
            store.change { updated }
        } catch (error: IOException) {
            try {
                reconcile(id, store.read())
            } catch (cleanup: IOException) {
                error.addSuppressed(cleanup)
            }
            throw error
        }
        // Publication is complete. A leftover marker can be reconciled on the next startup.
        finishRecovery(id, committed)
        return committed
    }

    private fun recoverPending(registry: Registry): VolumeRecovery = journal.pending().fold(VolumeRecovery()) { summary, id ->
        when (finishRecovery(id, registry)) {
            RecoveryResult.RETAINED -> summary.copy(retained = summary.retained + 1)
            RecoveryResult.CLEARED -> summary.copy(cleared = summary.cleared + 1)
            RecoveryResult.DEFERRED -> summary.copy(deferred = summary.deferred + 1)
        }
    }

    private fun finishRecovery(id: UUID, registry: Registry): RecoveryResult = try {
        reconcile(id, registry)
    } catch (error: IOException) {
        Log.w("PhoneVolumes", "Profile volume recovery deferred: ${error.javaClass.simpleName}")
        RecoveryResult.DEFERRED
    }

    private fun reconcile(id: UUID, registry: Registry): RecoveryResult {
        val published = registry.phones.any { it.id == id.toString() && it.volumePrepared }
        if (published) {
            if (!storage.isPrepared(id)) throw IOException("Published phone storage is missing.")
        } else {
            storage.discardIncomplete(id)
        }
        journal.finish(id)
        return if (published) RecoveryResult.RETAINED else RecoveryResult.CLEARED
    }
}

internal class PhoneVolumeJournal(private val root: File) {
    fun begin(id: UUID) = profileStorageIo {
        ensureProfileDirectory(root)
        ensureProfileDirectory(File(root, id.toString()))
        syncProfileDirectory(root)
        syncProfileDirectory(requireNotNull(root.parentFile))
    }

    fun pending(): List<UUID> = profileStorageIo {
        if (!profileDirectoryExists(root)) return@profileStorageIo emptyList()
        val entries = root.listFiles() ?: throw IOException("Could not list pending phone storage.")
        entries.map { entry ->
            if (!Rules.validId(entry.name) || !profileDirectoryExists(entry)) throw IOException("Invalid pending phone storage.")
            UUID.fromString(entry.name)
        }
    }

    fun finish(id: UUID) = profileStorageIo {
        val marker = File(root, id.toString())
        if (profileDirectoryExists(marker)) {
            Os.remove(marker.path)
            syncProfileDirectory(root)
        }
    }
}
