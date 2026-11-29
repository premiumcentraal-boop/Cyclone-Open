package com.cyclone.open.core

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Exercises OS user isolation on the dedicated CI emulator. */
@ProcessRestartCase
@RunWith(AndroidJUnit4::class)
class NativeWorkspaceIsolationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun establishSystemUserState() {
        assertEquals(NativeWorkspaceState(NativeWorkspaceKind.SYSTEM_USER, true), NativeWorkspaceBridge.current(context))
        writeWorkspace("System fixture", 7)
    }

    @Test
    fun verifySecondaryUserIsolation() {
        assertEquals(NativeWorkspaceState(NativeWorkspaceKind.OTHER_USER, true), NativeWorkspaceBridge.current(context))
        assertEquals(Registry(), registry().read())
        assertFalse(ProfileStorage(context).isPrepared(volumeId()))
        writeWorkspace("Secondary fixture", 11)
        assertWorkspace("Secondary fixture", 11)
    }

    @Test
    fun verifySystemUserReturn() {
        assertEquals(NativeWorkspaceState(NativeWorkspaceKind.SYSTEM_USER, true), NativeWorkspaceBridge.current(context))
        assertWorkspace("System fixture", 7)
    }

    private fun runId(): String {
        val run = requireNotNull(InstrumentationRegistry.getArguments().getString("workspaceRun"))
        require(run.matches(Regex("[0-9]+-[0-9]+")))
        return run
    }

    private fun registry() = RegistryStore(File(context.noBackupFilesDir, "workspace-${runId()}.json"))
    private fun volumeId() = UUID.nameUUIDFromBytes("workspace-${runId()}".toByteArray())

    private fun writeWorkspace(name: String, marker: Byte) {
        val id = volumeId()
        val image = ImageRecord(UUID.randomUUID().toString(), "CI fixture", 15, "content://fixture/image", "a".repeat(64), 1)
        registry().change { Rules.addPhone(Rules.addImage(it, image), name, image.id, RuntimeKind.LOCAL_VM, 3072, id = id.toString()) }
        val storage = ProfileStorage(context)
        storage.prepare(id)
        storage.write(id, ProfileStorage.Area.FILES, "marker", byteArrayOf(marker))
    }

    private fun assertWorkspace(name: String, marker: Byte) {
        val id = volumeId()
        assertEquals(id.toString(), registry().read().selected)
        assertEquals(name, registry().read().phones.single().name)
        assertEquals(marker, ProfileStorage(context).read(id, ProfileStorage.Area.FILES, "marker")?.single())
    }
}
