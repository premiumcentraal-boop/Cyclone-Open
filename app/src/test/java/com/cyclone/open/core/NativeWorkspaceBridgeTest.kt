package com.cyclone.open.core

import org.junit.Assert.assertEquals
import org.junit.Test

class NativeWorkspaceBridgeTest {
    private val unlocked = NativeWorkspaceState(NativeWorkspaceKind.SYSTEM_USER, true)

    @Test
    fun onlyAndroidSettingsActionsAreAttemptedAndFallbackIsExplicit() {
        val actions = mutableListOf<String>()
        assertEquals(NativeSettingsResult.GENERAL_SETTINGS, NativeWorkspaceBridge.open(unlocked) { action ->
            actions += action
            action == "android.settings.SETTINGS"
        })
        assertEquals(listOf("android.settings.USER_SETTINGS", "android.settings.SETTINGS"), actions)
        assertEquals(NativeSettingsResult.UNAVAILABLE, NativeWorkspaceBridge.open(unlocked) { false })
    }

    @Test
    fun lockedAndUnknownUsersDoNotDispatchSettingsIntents() {
        assertEquals(NativeSettingsResult.LOCKED, NativeWorkspaceBridge.open(unlocked.copy(unlocked = false)) {
            error("Locked workspaces cannot dispatch settings")
        })
        assertEquals(NativeSettingsResult.UNAVAILABLE, NativeWorkspaceBridge.open(unlocked.copy(unlocked = null)) {
            error("Unknown unlock state cannot dispatch settings")
        })
    }
}
