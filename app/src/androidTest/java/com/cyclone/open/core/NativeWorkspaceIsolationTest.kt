package com.cyclone.open.core

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Exercises OS user isolation on the dedicated CI emulator. */
@ProcessRestartCase
@RunWith(AndroidJUnit4::class)
class NativeWorkspaceIsolationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun establishSystemUserState() {
        assertEquals(NativeWorkspaceKind.SYSTEM_USER, NativeWorkspaceBridge.current(context))
        marker().writeText("system-fixture")
    }

    @Test
    fun verifySecondaryUserIsolation() {
        assertEquals(NativeWorkspaceKind.OTHER_USER, NativeWorkspaceBridge.current(context))
        val scope = marker()
        assertFalse(scope.exists())
        scope.writeText("secondary-fixture")
        assertEquals("secondary-fixture", scope.readText())
    }

    @Test
    fun verifySystemUserReturn() {
        assertEquals(NativeWorkspaceKind.SYSTEM_USER, NativeWorkspaceBridge.current(context))
        assertEquals("system-fixture", marker().readText())
    }

    private fun marker(): File {
        val run = requireNotNull(InstrumentationRegistry.getArguments().getString("workspaceRun"))
        require(run.matches(Regex("[0-9]+-[0-9]+")))
        return File(context.filesDir, "workspace-$run.txt")
    }
}
