package com.cyclone.open.ui

import androidx.activity.compose.setContent
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import com.cyclone.open.core.DraftGrantStatus
import com.cyclone.open.core.DraftHealth
import com.cyclone.open.core.DraftRequest
import com.cyclone.open.core.DraftReviews
import com.cyclone.open.core.DraftVolumeStatus
import com.cyclone.open.core.ReferenceCatalogReader
import com.cyclone.open.core.Registry
import com.cyclone.open.MainActivity
import com.cyclone.open.OpenRegistryViewModel
import com.cyclone.open.OpenScreen
import com.cyclone.open.core.ImageRecord
import com.cyclone.open.core.PhoneRecord
import com.cyclone.open.core.RuntimeKind
import com.cyclone.open.core.VolumeRecovery
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class OpenProfileUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun auroraExposesAndroidHomeFromTheRealApp() {
        compose.onNodeWithText("Aurora").performClick()
        compose.onNodeWithText("Return to Android Home").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Return to Android Home").assertDoesNotExist()
    }

    @Test
    fun auroraKeepsHomeAvailableWhileOfferingRecovery() {
        val opened = AtomicBoolean()
        compose.runOnUiThread {
            compose.activity.setContent {
                OpenGlass.Theme {
                    AuroraSheet(null, true, {}, {}, {}, recovery = VolumeRecovery(deferred = 1),
                        openOperations = { opened.set(true) })
                }
            }
        }
        compose.onNodeWithText("Return to Android Home").assertIsDisplayed()
        compose.onNodeWithText("Review recovery").performClick()
        assertTrue(opened.get())
    }

    @Test
    fun navigationSelectionSurvivesActivityRecreation() {
        compose.onNodeWithText("Health", ignoreCase = false).performClick()
        compose.onNodeWithText("Node health").assertIsDisplayed()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Node health").assertIsDisplayed()
    }

    @Test
    fun compactLightControllerDestinationsRemainReachableAtLargeFontScale() {
        themedController(dark = false, widthDp = 320, fontScale = 1.5f)
        for ((destination, title) in listOf(
            "Images" to "Image library", "Health" to "Node health", "Settings" to "App settings",
            "Phones" to "Your phones", "Live" to "Live control"
        )) {
            compose.onNodeWithText("Navigation menu").performClick()
            compose.onNodeWithText(destination).assertIsDisplayed().performClick()
            compose.onNodeWithText(title).assertIsDisplayed()
        }
        compose.onNodeWithText("No guest connected").assertIsDisplayed()
        compose.onNodeWithText("Navigation menu").performClick()
        compose.onNodeWithText("Live").assertIsSelected()
        saveScreenshot("light-320dp-150pct-live.png")
    }

    @Test
    fun darkControllerRetainsHostEscape() {
        themedController(dark = true, widthDp = 360, fontScale = 1f)
        compose.onNodeWithText("Live").performClick()
        compose.onNodeWithText("Open Aurora").performClick()
        compose.onNodeWithText("Return to Android Home").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        saveScreenshot("dark-360dp-100pct-live.png")
    }

    private fun themedController(dark: Boolean, widthDp: Int, fontScale: Float) {
        val activity = compose.activity
        val controller = ViewModelProvider(activity)[OpenRegistryViewModel::class.java]
        compose.runOnUiThread {
            activity.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    OpenGlass.Theme(darkTheme = dark) {
                        Column(Modifier.widthIn(max = widthDp.dp).fillMaxHeight().testTag("Controller viewport")) {
                            OpenScreen(activity, controller)
                        }
                    }
                }
            }
        }
    }

    private fun saveScreenshot(name: String) {
        val directory = File(compose.activity.filesDir, "ui-evidence").apply { mkdirs() }
        val bitmap = compose.onNodeWithTag("Controller viewport").captureToImage().asAndroidBitmap()
        File(directory, name).outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test
    fun liveControlAndSettingsExposeOnlyAvailableActions() {
        compose.onNodeWithText("Live").performClick()
        compose.onNodeWithText("No guest connected").assertIsDisplayed()
        compose.onNodeWithText("Open Aurora").performClick()
        compose.onNodeWithText("Return to Android Home").assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("Storage and privacy").assertIsDisplayed()
        compose.onNodeWithText("Show upstream license").performClick()
        compose.onNodeWithText("MIT License", substring = true).assertExists()
    }

    @Test
    fun selectedDraftAndActionsHaveAccessibilitySemanticsWithReducedMotion() {
        val renamed = AtomicBoolean()
        val phone = PhoneRecord(UUID.randomUUID().toString(), "Harbor", RuntimeKind.LOCAL_VM, "image", 3072)
        compose.runOnUiThread {
            compose.activity.setContent {
                OpenGlass.Theme {
                    CompositionLocalProvider(LocalReducedMotion provides true) {
                        PhoneProfileCard(phone, 15, true, false, {}, { renamed.set(true) }, {})
                    }
                }
            }
        }
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected draft"))
            .assertIsSelected()
        compose.onNodeWithText("Local Android guest backend not implemented. Pixel AVF and graphics require verification.")
            .assertIsDisplayed()
        compose.onNodeWithContentDescription("Rename Harbor").performClick()
        assertTrue(renamed.get())
    }

    @Test
    fun imageSearchFindsAndSelectsReferencesBeyondTheFirstEight() {
        val images = (1..16).map { number ->
            val id = UUID.randomUUID().toString()
            ImageRecord(id, "Image $number", 15, "content://test/$id", "a".repeat(64), 1)
        }
        compose.runOnUiThread {
            compose.activity.setContent {
                var query by remember { mutableStateOf("") }
                var selection by remember { mutableStateOf(images.first().id) }
                OpenGlass.Theme {
                    Column { DraftImagePicker(images, query, selection, true, { query = it }, { selection = it }) }
                }
            }
        }
        compose.onNodeWithText("Search images").performTextInput("Image 16")
        compose.onNode(hasText("Image 16") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
            .performClick().assertIsSelected()
    }

    @Test
    fun draftReviewSeparatesReferenceTargetsFromUnavailableRuntimeAtLargeFontScale() {
        val image = ImageRecord(UUID.randomUUID().toString(), "AOSP", 15, "content://test/image", "a".repeat(64), 1)
        val catalog = ReferenceCatalogReader.load(compose.activity)
        val reference = catalog.references.last()
        val request = DraftRequest("Design review", reference.key, image.id, RuntimeKind.LOCAL_VM, 3072)
        val review = DraftReviews.prepare(Registry(images = listOf(image)), catalog, request)
        compose.runOnUiThread {
            compose.activity.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                    OpenGlass.Theme { Column(Modifier.widthIn(max = 320.dp)) { DraftReviewPanel(review) } }
                }
            }
        }
        compose.onNodeWithText("Galaxy S22-class · Virtual reference").assertIsDisplayed()
        compose.onNodeWithText("samsung.com", substring = true).assertExists()
        compose.onNodeWithText("Runtime compatibility · Not run").assertExists()
        compose.onNodeWithText("Local VM · Guest backend unavailable").assertIsDisplayed()
    }

    @Test
    fun runtimeDoctorShowsSeparateBootAndEcosystemGates() {
        compose.onNodeWithText("Health").performClick()
        compose.onNodeWithText("Runtime Doctor").assertIsDisplayed()
        compose.onNodeWithText("Local VM (Pixel AVF) · Blocked").assertExists()
        compose.onNodeWithText("Remote VM (Cuttlefish) · Blocked").assertExists()
        compose.onNodeWithText("Guest boot · Not run").assertExists()
        compose.onNodeWithText("Google Play licensing · Not run").assertExists()
        compose.onNodeWithText("Certification · Not run").assertExists()
    }

    @Test
    fun draftDoctorHidesFactsFromThePriorSelection() {
        val phone = PhoneRecord(UUID.randomUUID().toString(), "Harbor", RuntimeKind.LOCAL_VM, "image", 3072)
        val observation = mutableStateOf(DraftHealth(UUID.randomUUID().toString(), DraftVolumeStatus.PRESENT, DraftGrantStatus.HELD))
        compose.runOnUiThread {
            compose.activity.setContent { OpenGlass.Theme { DraftHealthPanel(phone, observation.value) } }
        }
        compose.onNodeWithText("Refresh checks for this draft.").assertIsDisplayed()
        compose.onNodeWithText("Image read grant · Held").assertDoesNotExist()
        compose.runOnUiThread { observation.value = DraftHealth(phone.id, DraftVolumeStatus.MISSING, DraftGrantStatus.HELD) }
        compose.onNodeWithText("Draft volume · Missing").assertIsDisplayed()
        compose.onNodeWithText("Image read grant · Held").assertIsDisplayed()
    }
}
