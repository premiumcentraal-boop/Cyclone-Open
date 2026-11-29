package com.cyclone.open

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cyclone.open.core.CatalogUnavailableException
import com.cyclone.open.core.ControllerObservation
import com.cyclone.open.core.ControllerAction
import com.cyclone.open.core.DraftHealth
import com.cyclone.open.core.DraftRequest
import com.cyclone.open.core.DraftReview
import com.cyclone.open.core.DraftReviewException
import com.cyclone.open.core.ImageReferenceException
import com.cyclone.open.core.ImageReferences
import com.cyclone.open.core.JsonDirectory
import com.cyclone.open.core.LogBus
import com.cyclone.open.core.InsufficientProfileStorageException
import com.cyclone.open.core.PhoneVolumeRepository
import com.cyclone.open.core.ProfileBackup
import com.cyclone.open.core.ProfileBackups
import com.cyclone.open.core.ProfileStorage
import com.cyclone.open.core.ReferenceCatalog
import com.cyclone.open.core.ReferenceCatalogReader
import com.cyclone.open.core.ReferenceKey
import com.cyclone.open.core.RegistryReadException
import com.cyclone.open.core.RegistryStore
import com.cyclone.open.core.RegistryWriteException
import com.cyclone.open.core.Rules
import com.cyclone.open.core.RuntimeDoctor
import com.cyclone.open.core.VolumeRecovery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal data class RegistryOperationState(
    val busy: Boolean = false,
    val error: String? = null,
    val notice: String? = null,
    val completedChanges: Long = 0
)

internal sealed interface CatalogState {
    data object Loading : CatalogState
    data object Unavailable : CatalogState
    data class Loaded(val catalog: ReferenceCatalog) : CatalogState
}

internal class OpenRegistryViewModel(application: Application) : AndroidViewModel(application) {
    private val store = RegistryStore.get(application)
    private val volumes = PhoneVolumeRepository(application, store)
    private val images = ImageReferences(store, application.contentResolver)
    private val profileStorage = ProfileStorage(application)
    private val savedBackups = ProfileBackups(JsonDirectory(File(application.noBackupFilesDir, "draft-backups-v1")))
    private val logBus = LogBus.get(application)
    private val backupState = MutableStateFlow<List<Pair<String, ProfileBackup>>>(emptyList())
    private val operationState = MutableStateFlow(RegistryOperationState())
    private val catalogState = MutableStateFlow<CatalogState>(CatalogState.Loading)
    private val draftReview = MutableStateFlow<DraftReview?>(null)
    private val controllerObservation = MutableStateFlow<ControllerObservation?>(null)
    private val draftObservation = MutableStateFlow<DraftHealth?>(null)
    private val volumeRecovery = MutableStateFlow(VolumeRecovery())
    val registry = store.committed
    val operation = operationState.asStateFlow()
    val catalog = catalogState.asStateFlow()
    val review = draftReview.asStateFlow()
    val hostObservation = controllerObservation.asStateFlow()
    val draftHealth = draftObservation.asStateFlow()
    val recovery = volumeRecovery.asStateFlow()
    val backups = backupState.asStateFlow()
    val history = logBus.history

    init { refresh() }

    fun refresh() = submit(closeDialog = false) {
        logBus.startProcess()
        controllerObservation.value = RuntimeDoctor.observe(getApplication())
        catalogState.value = try {
            CatalogState.Loaded(ReferenceCatalogReader.load(getApplication()))
        } catch (_: CatalogUnavailableException) {
            CatalogState.Unavailable
        }
        val current = volumes.open { volumeRecovery.value = it }
        images.reconcile()
        draftObservation.value = RuntimeDoctor.inspectDraft(current, profileStorage, images)
        backupState.value = savedBackups.list()
    }

    fun refreshHealth() = submit(closeDialog = false) {
        controllerObservation.value = RuntimeDoctor.observe(getApplication())
        draftObservation.value = store.committed.value?.let { RuntimeDoctor.inspectDraft(it, profileStorage, images) }
    }

    fun reviewDraft(request: DraftRequest) = submit(closeDialog = false) {
        val loaded = catalogState.value as? CatalogState.Loaded
            ?: throw DraftReviewException("The reference catalog is unavailable. Reload it before creating a draft.")
        draftReview.value = volumes.reviewDraft(loaded.catalog, request)
    }

    fun saveBackup(phoneId: String) = submit(closeDialog = false, notice = "Draft settings backed up on this device.") {
        logBus.track(ControllerAction.SAVE_BACKUP) {
            savedBackups.save(ProfileBackup.capture(store.read(), phoneId))
        }
        backupState.value = savedBackups.list()
    }

    fun deleteBackup(id: String) = submit {
        logBus.track(ControllerAction.REMOVE_BACKUP) { savedBackups.delete(id) }
        backupState.value = savedBackups.list()
    }

    fun reviewRestore(id: String, reference: ReferenceKey) = submit(closeDialog = false) {
        val loaded = catalogState.value as? CatalogState.Loaded
            ?: throw DraftReviewException("The reference catalog is unavailable.")
        val backup = savedBackups.list().singleOrNull { it.first == id }?.second
            ?: throw DraftReviewException("This backup is unavailable.")
        draftReview.value = volumes.reviewDraft(loaded.catalog, backup.request(store.read(), reference))
    }

    fun clearDraftReview() {
        draftReview.value = null
    }

    fun publishDraft(restore: Boolean = false) = submit {
        val approved = draftReview.value ?: throw DraftReviewException("Review the draft before saving.")
        try {
            val action = if (restore) ControllerAction.RESTORE_DRAFT else ControllerAction.CREATE_DRAFT
            logBus.track(action) { stage ->
                volumes.publishDraft(ReferenceCatalogReader.load(getApplication()), approved, stage)
            }
            clearDraftReview()
        } catch (error: DraftReviewException) {
            clearDraftReview()
            throw error
        } catch (error: CatalogUnavailableException) {
            clearDraftReview()
            catalogState.value = CatalogState.Unavailable
            throw error
        }
    }

    fun select(id: String) = submit(closeDialog = false) { store.change { Rules.select(it, id) } }
    fun rename(id: String, name: String) = submit { store.change { Rules.rename(it, id, name) } }
    fun removePhone(id: String) = submit { store.change { Rules.remove(it, id) } }
    fun removeImage(id: String) = submit { images.remove(id) }
    fun importImage(uri: Uri, name: String, version: Int, digest: String) = submit { images.add(uri, name, version, digest) }

    fun recheckImage(id: String) = submit(closeDialog = false, notice = "Image matches its saved checksum.") {
        images.recheck(id)
    }

    fun restoreImageAccess(id: String, uri: Uri) = submit(closeDialog = false, notice = "Image access restored.") {
        images.restoreAccess(id, uri)
    }

    private fun submit(closeDialog: Boolean = true, notice: String? = null, task: suspend () -> Unit) {
        val before = operationState.value
        if (before.busy) return
        operationState.value = before.copy(busy = true, error = null, notice = null)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { task() }
                operationState.value = before.copy(
                    busy = false,
                    error = null,
                    notice = notice,
                    completedChanges = before.completedChanges + if (closeDialog) 1 else 0
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                operationState.value = before.copy(busy = false, error = message(error), notice = null)
            }
        }
    }

    private fun message(error: Exception): String = when (error) {
        is InsufficientProfileStorageException, is ImageReferenceException,
        is DraftReviewException, is CatalogUnavailableException -> error.message.orEmpty()
        is RegistryReadException -> "Saved records could not be read. Reload the registry to retry."
        is RegistryWriteException -> "The change could not be confirmed. Reload the registry before retrying."
        is IllegalArgumentException -> "Invalid configuration. Check the fields and try again."
        else -> "The operation could not be completed."
    }
}
