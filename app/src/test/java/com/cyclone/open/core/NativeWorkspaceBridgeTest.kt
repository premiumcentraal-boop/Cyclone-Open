package com.cyclone.open.core

import org.junit.Assert.assertEquals
import org.junit.Test

class NativeWorkspaceBridgeTest {
    @Test
    fun onlyAndroidSettingsActionsAreAttemptedAndFallbackIsExplicit() {
        val actions = mutableListOf<String>()
        assertEquals(NativeSettingsResult.GENERAL_SETTINGS, NativeWorkspaceBridge.open { action ->
            actions += action
            action == "android.settings.SETTINGS"
        })
        assertEquals(listOf("android.settings.USER_SETTINGS", "android.settings.SETTINGS"), actions)
        assertEquals(NativeSettingsResult.UNAVAILABLE, NativeWorkspaceBridge.open { false })
    }
}
