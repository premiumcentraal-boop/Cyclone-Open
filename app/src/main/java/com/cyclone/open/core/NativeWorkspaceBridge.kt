package com.cyclone.open.core

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.UserManager
import android.provider.Settings

internal enum class NativeWorkspaceKind { SYSTEM_USER, MANAGED_PROFILE, OTHER_USER, UNKNOWN }
internal enum class NativeSettingsResult { USER_SETTINGS, GENERAL_SETTINGS, UNAVAILABLE }

/** The current Android user is observable. Switching and provisioning remain Android-owned. */
internal object NativeWorkspaceBridge {
    fun current(context: Context): NativeWorkspaceKind = runCatching {
        val users = context.getSystemService(UserManager::class.java) ?: return NativeWorkspaceKind.UNKNOWN
        when {
            users.isManagedProfile -> NativeWorkspaceKind.MANAGED_PROFILE
            users.isSystemUser -> NativeWorkspaceKind.SYSTEM_USER
            else -> NativeWorkspaceKind.OTHER_USER
        }
    }.getOrDefault(NativeWorkspaceKind.UNKNOWN)

    fun open(activity: Activity): NativeSettingsResult = open { action ->
        try {
            activity.startActivity(Intent(action))
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    internal fun open(launch: (String) -> Boolean): NativeSettingsResult = when {
        launch("android.settings.USER_SETTINGS") -> NativeSettingsResult.USER_SETTINGS
        launch(Settings.ACTION_SETTINGS) -> NativeSettingsResult.GENERAL_SETTINGS
        else -> NativeSettingsResult.UNAVAILABLE
    }
}
