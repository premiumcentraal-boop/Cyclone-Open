package com.cyclone.open.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.cyclone.open.core.PhoneRecord

@Composable
internal fun LiveControlPanel(selectedDraft: PhoneRecord?, openAurora: () -> Unit, openHealth: () -> Unit) = GlassPanel {
    Text("No guest connected", style = MaterialTheme.typography.titleLarge)
    selectedDraft?.let { Text("Selected draft · ${it.name}") }
    Text("Android Home is available in Aurora.", color = OpenGlass.Muted)
    TextButton(onClick = openAurora) { Text("Open Aurora") }
    TextButton(onClick = openHealth) { Text("Check runtime readiness") }
}

@Composable
internal fun SettingsPanel() = GlassPanel {
    Text("Storage and privacy", style = MaterialTheme.typography.titleLarge)
    Text("Draft settings and backups are stored on this device. Keep a separate copy of source images before clearing app data.")
    Text("Glass motion follows the Android animation setting.", color = OpenGlass.Muted)
    Text("Cyclone Open · com.cyclone.open", style = MaterialTheme.typography.titleMedium)
    var showLicense by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { showLicense = !showLicense }) {
        Text(if (showLicense) "Hide upstream license" else "Show upstream license")
    }
    if (showLicense) {
        val assets = LocalContext.current.assets
        val license = remember(assets) {
            runCatching { assets.open("Cyclone-Cloak-MIT.txt").bufferedReader().use { it.readText() } }.getOrNull()
        }
        Text(license ?: "Bundled license unavailable.", color = OpenGlass.Muted)
    }
}
