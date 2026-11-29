/*
 * Adapted from premiumcentraal-boop/Cyclone @ 1ad783823c79960d9cc09935e8f46253c3823dcc
 * apps/mobile/app/src/main/java/com/cyclone/mobile/ui/overlay/glass/TiltGlass.kt
 * apps/mobile/app/src/main/java/com/cyclone/mobile/ui/overlay/glass/GlassKit.kt
 * apps/mobile/app/src/main/java/com/cyclone/mobile/ui/overlay/glass/GlassTools.kt
 * Proprietary source, owner-authorized reuse. Keeps the glass rim, contrast and tool semantics.
 * Also adapted from premiumcentraal-boop/Cyclone-Cloak @ 62a05e4a966119908125016211096983cb258529
 * android/app/src/main/java/dev/cyclone/cloak/ui/CloakTheme.kt
 * android/app/src/main/java/dev/cyclone/cloak/ui/CloakDesign.kt
 * MIT, Copyright (c) 2026 Cyclone Cloak contributors. See docs/licenses/Cyclone-Cloak-MIT.txt.
 * Uses a single app palette and honors Android's animator duration scale.
 */
package com.cyclone.open.ui

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal object OpenGlass {
    val Mint: Color @Composable get() = MaterialTheme.colorScheme.primary
    val Muted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
    private val dark = darkColorScheme(
        primary = Color(0xFFA8E5D2),
        onPrimary = Color(0xFF122D26),
        background = Color(0xFF10151B),
        onBackground = Color(0xFFEAF5F1),
        surface = Color(0xFF202B35),
        onSurface = Color(0xFFEAF5F1),
        surfaceVariant = Color(0xFF283647),
        onSurfaceVariant = Color(0xFFBDC9D4),
        outlineVariant = Color(0xFF526373),
        secondary = Color(0xFFBECBE9), secondaryContainer = Color(0xFF2E4946), onSecondaryContainer = Color(0xFFE1FAF2),
        primaryContainer = Color(0xFF2A5550), onPrimaryContainer = Color(0xFFE1FAF2)
    )
    private val light = lightColorScheme(
        primary = Color(0xFF17584B), onPrimary = Color.White,
        primaryContainer = Color(0xFFC9EBE1), onPrimaryContainer = Color(0xFF123B34),
        background = Color(0xFFF1F5F7), onBackground = Color(0xFF1D2A33),
        surface = Color(0xFFF9FCFC), onSurface = Color(0xFF1D2A33),
        surfaceVariant = Color(0xFFE3EBF0), onSurfaceVariant = Color(0xFF475762),
        outlineVariant = Color(0xFF879CA8), secondary = Color(0xFF344F77),
        secondaryContainer = Color(0xFFD8EBE6), onSecondaryContainer = Color(0xFF123B34)
    )

    @Composable
    fun Theme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
        val resolver = LocalContext.current.contentResolver
        val setting = Settings.Global.ANIMATOR_DURATION_SCALE
        fun reducedMotion() = Settings.Global.getFloat(resolver, setting, 1f) == 0f
        var reduceMotion by remember(resolver) { mutableStateOf(reducedMotion()) }
        DisposableEffect(resolver) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { reduceMotion = reducedMotion() }
            }
            resolver.registerContentObserver(Settings.Global.getUriFor(setting), false, observer)
            onDispose { resolver.unregisterContentObserver(observer) }
        }
        val colors = if (darkTheme) dark else light
        CompositionLocalProvider(LocalReducedMotion provides reduceMotion) {
            MaterialTheme(colorScheme = colors) {
                CompositionLocalProvider(LocalContentColor provides colors.onSurface, content = content)
            }
        }
    }
}

internal val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
internal fun GlassPanel(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val restShine = GlassOptics.power(GlassOptics.REST_X, GlassOptics.REST_Y)
    val shine by animateFloatAsState(
        if (selected) 1f else 0f,
        animationSpec = if (LocalReducedMotion.current) snap() else tween(180),
        label = "Selection highlight"
    )
    val accent = lerp(OpenGlass.Mint.copy(alpha = restShine * .36f), OpenGlass.Mint, shine)
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth()
            .background(Brush.linearGradient(listOf(colors.surfaceVariant, colors.surface, colors.background)), shape)
            .border(1.dp, Brush.linearGradient(listOf(accent, colors.outlineVariant)), shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
internal fun GlassTool(label: String, target: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.semantics { contentDescription = "$label $target" }
    ) {
        Text(label, Modifier.clearAndSetSemantics { })
    }
}
