package com.klein.studentplanner

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class AssignmentEditorTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before
    fun openNewEditor() {
        compose.waitUntil(7_000) { node("new-assignment").isDisplayed() }
        node("new-assignment").performClick()
        node("editor").assertIsDisplayed()
    }

    @Test
    @OptIn(ExperimentalMaterial3Api::class)
    fun editorSelectsImportanceStandardColorCompletionAndDeadline() {
        capture("editor")
        for (importance in listOf("LOW", "HIGH", "NORMAL")) {
            node("importance-$importance").performScrollTo().performClick().assertIsSelected()
        }
        node("color-#B9DDF7").performScrollTo().performClick().assertIsSelected()
        node("color-#FFFFFF").assertIsNotSelected()
        capture("standard-color")

        node("completion").performScrollTo().performClick().assertIsOn()
        node("details-completed").assertExists()
        capture("completed")
        node("completion").performClick().assertIsOff()
        node("details-active").assertExists()

        node("deadline-value").assertTextEquals("Без срока")
        node("deadline-edit").performScrollTo().performClick()
        node("calendar").assertIsDisplayed()
        val today = LocalDate.now()
        val selected = today.withDayOfMonth(if (today.dayOfMonth == 1) 2 else 1)
        val locale = Locale.forLanguageTag("ru")
        val dateDescription = DatePickerDefaults.dateFormatter().formatDate(
            selected.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            locale,
            forContentDescription = true,
        )
        compose.onNodeWithText(requireNotNull(dateDescription)).performClick()
        capture("calendar")
        node("deadline-confirm").performClick()
        node("deadline-value").assertTextEquals(selected.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)))
        node("deadline-clear").performScrollTo().performClick()
        node("deadline-value").assertTextEquals("Без срока")
    }

    @Test
    fun pickerDragBrightnessConfirmationAndCancelSurviveRecreation() {
        node("subject").performClick()
        waitForKeyboard(visible = true)
        node("subject").performTextReplacement("Алгебра")
        hideKeyboard()
        node("color-custom").performScrollTo().assertIsDisplayed().performTouchInput { longClick() }
        compose.waitUntil(5_000) { node("palette").isDisplayed() }
        capture("color-picker")
        val initial = textOf("picker-hex")
        node("palette").performTouchInput { click(Offset(width * .24f, height * .38f)) }
        val tapped = textOf("picker-hex")
        assertNotEquals(initial, tapped)
        node("palette").performTouchInput {
            swipe(Offset(width * .24f, height * .38f), Offset(width * .68f, height * .85f))
        }
        val dragged = textOf("picker-hex")
        assertNotEquals(tapped, dragged)
        node("brightness").performSemanticsAction(SemanticsActions.SetProgress) { it(.45f) }
        val dimmed = textOf("picker-hex")
        assertNotEquals(dragged, dimmed)
        capture("color-picker-brightness")

        compose.activityRule.scenario.recreate()
        node("picker-hex").assertTextEquals(dimmed)
        node("picker-confirm").performScrollTo().performClick()
        node("color-custom").assertIsSelected().assertContentDescriptionContains("Свой цвет $dimmed")
        node("subject").assertTextContains("Алгебра")
        capture("custom-color-confirmed")

        node("color-#FFFFFF").performScrollTo().performClick().assertIsSelected()
        node("color-custom").performClick().assertIsSelected()
        node("color-custom").performTouchInput { longClick() }
        node("picker-hex").assertTextEquals(dimmed)
        node("brightness").performSemanticsAction(SemanticsActions.SetProgress) { it(.1f) }
        node("picker-cancel").performScrollTo().performClick()
        node("color-custom").assertContentDescriptionContains("Свой цвет $dimmed")
        node("color-custom").performTouchInput { longClick() }
        node("picker-hex").assertTextEquals(dimmed)
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        node("color-custom").assertIsSelected().assertContentDescriptionContains("Свой цвет $dimmed")
        node("subject").assertTextContains("Алгебра")
    }

    @Test
    fun descriptionGrowsAndShrinksWithKeyboardAndDraftSurvivesRotation() {
        val description = node("description")
        description.performTextClearance()
        val minimumHeight = description.getUnclippedBoundsInRoot().run { bottom - top }
        description.performClick()
        waitForKeyboard(visible = true)
        val longText = (1..14).joinToString("\n") { "Пункт $it. Проверить результаты расчётов." }
        description.performTextInput("$longText\nКонец черновика.")
        description.assertTextContains("Конец черновика.", substring = true)
        assertTrue(description.getUnclippedBoundsInRoot().run { bottom - top } > minimumHeight)
        capture("long-description-ime")
        description.performTextClearance()
        assertEquals(minimumHeight, description.getUnclippedBoundsInRoot().run { bottom - top })
        description.performTextInput("Текст после сокращения")
        hideKeyboard()

        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        try {
            compose.waitUntil(8_000) {
                compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            node("description").assertTextContains("Текст после сокращения")
            capture("landscape")
            node("color-custom").performScrollTo().assertIsDisplayed()
            node("importance-HIGH").performScrollTo().performClick().assertIsSelected()
        } finally {
            compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }

    private fun node(tag: String) = compose.onNodeWithTag(tag)

    private fun textOf(tag: String): String = node(tag).fetchSemanticsNode().config[SemanticsProperties.Text].single().text

    private fun hideKeyboard() {
        compose.activityRule.scenario.onActivity {
            WindowCompat.getInsetsController(it.window, it.window.decorView).hide(WindowInsetsCompat.Type.ime())
        }
        waitForKeyboard(visible = false)
    }

    private fun waitForKeyboard(visible: Boolean) {
        compose.waitUntil(7_000) {
            compose.runOnIdle {
                ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == visible
            }
        }
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("screenshots") != "true") return
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        compose.waitForIdle()
        // The system screenshot can lag behind Compose when switching views or windows.
        if (name in setOf("calendar", "landscape", "color-picker")) SystemClock.sleep(750)
        val directory = File(instrumentation.targetContext.filesDir, "hw3-evidence").apply { mkdirs() }
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(directory, "$name.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
    }
}
