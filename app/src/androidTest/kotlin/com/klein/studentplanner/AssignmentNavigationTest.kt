package com.klein.studentplanner

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.ui.PICKER_ENTER_MILLIS
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AssignmentNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before
    fun waitForAssignments() = waitForList()

    @Test
    fun createsValidAssignmentOnceAndEditsTheSameId() {
        node("new-assignment").performTouchInput { doubleClick() }
        assertEquals("", node("subject").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        assertEquals("", node("description").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        node("deadline-value").assertTextEquals("Без срока")
        node("completion").assertIsOff()
        node("importance-NORMAL").assertIsSelected()
        node("color-#FFFFFF").assertIsSelected()
        capture("create")
        node("assignment-save").performClick()
        compose.onNodeWithTag("subject-required", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("description-required", useUnmergedTree = true).assertExists()
        fill("Дискретная математика", "Подготовить доказательство")
        node("assignment-save").performScrollTo().performTouchInput { doubleClick() }
        waitForList()
        node("assignment-list").assertIsDisplayed()
        val id = idFor("Дискретная математика")
        compose.onAllNodesWithText("Дискретная математика").assertCountEquals(1)
        capture("saved")

        compose.onNodeWithText("Дискретная математика").performClick()
        node("subject").assertTextContains("Дискретная математика")
        node("description").assertTextContains("Подготовить доказательство")
        capture("edit")
        fill("Дискретная математика", "Проверить доказательство")
        node("importance-HIGH").performScrollTo().performClick()
        node("assignment-save").performScrollTo().performClick()
        waitForList()
        assertEquals(id, idFor("Дискретная математика"))
        compose.onNodeWithText("Проверить доказательство").assertExists()
        compose.onNodeWithText("Подготовить доказательство").assertDoesNotExist()
        compose.onAllNodesWithText("Дискретная математика").assertCountEquals(1)
    }

    @Test
    fun cardsGrowAndSwipeOnlyRevealsDeleteUntilConfirmed() {
        val longText = "Измерить период.\nПовторить измерение.\nНайти среднее.\nОценить разброс.\nЗаписать вывод."
        create("Длинная карточка", longText)
        create("Средняя карточка", "Повторить теорию.\nРешить задачу.")
        create("Короткая карточка", "Прочитать.")
        val short = idFor("Короткая карточка")
        val middle = idFor("Средняя карточка")
        val long = idFor("Длинная карточка")
        assertTrue(heightOf(short) < heightOf(middle))
        assertTrue(heightOf(middle) < heightOf(long))
        compose.onNodeWithText(longText).assertIsDisplayed()
        capture("card-heights")

        node("assignment-$middle").performTouchInput {
            swipe(Offset(width * .86f, height * .5f), Offset(width * .20f, height * .5f), 400)
        }
        node("delete-$middle").assertIsDisplayed()
        node("assignment-$middle").assertExists()
        capture("swipe")
        node("delete-$middle").performClick()
        node("delete-cancel").performClick()
        node("assignment-$middle").assertExists()
        node("delete-$middle").performClick()
        node("delete-confirm").performClick()
        compose.waitUntil(7_000) { !node("assignment-$middle").isDisplayed() }
        waitForList()
        node("assignment-$middle").assertDoesNotExist()
        node("delete-$short").assertDoesNotExist()
        node("delete-$long").assertDoesNotExist()
        node("assignment-$short").assertExists()
        node("assignment-$long").assertExists()
        capture("deleted")
    }

    @Test
    fun preservesSessionAndDraftAcrossRotationAndDiscardsChangesOnBothBackActions() {
        create("Химия", "Сверить формулы")
        val id = idFor("Химия")
        withLandscape {
            node("assignment-$id").assertExists()
            capture("landscape")
        }
        compose.onNodeWithText("Химия").performClick()
        fill("Химия", "Правка перед поворотом")
        withLandscape { node("description").assertTextContains("Правка перед поворотом") }
        node("description").assertTextContains("Правка перед поворотом")
        pressBack()
        node("discard-cancel").performClick()
        node("description").assertTextContains("Правка перед поворотом")
        pressBack()
        node("discard-confirm").performClick()
        compose.onNodeWithText("Сверить формулы").assertExists()
        compose.onNodeWithText("Правка перед поворотом").assertDoesNotExist()

        node("new-assignment").performClick()
        fill("Черновик", "Временное описание")
        node("assignment-back").performScrollTo().performClick()
        node("discard-confirm").performClick()
        node("assignment-list").assertIsDisplayed()
        compose.onNodeWithText("Черновик").assertDoesNotExist()
        pressBack()
        compose.waitUntil(7_000) { compose.activityRule.scenario.state != Lifecycle.State.RESUMED }
    }

    @Test
    fun pickerSlidesFromBelowAndReturnsColorAfterRotation() {
        node("new-assignment").performClick()
        fill("Компьютерная графика", "Подготовить палитру проекта")
        node("importance-HIGH").performScrollTo().performClick()
        val swatch = node("color-custom").performScrollTo()
        compose.mainClock.autoAdvance = false
        try {
            swatch.performTouchInput { longClick() }
            compose.mainClock.advanceTimeBy(110)
            val movingTop = node("color-picker").getUnclippedBoundsInRoot().top
            compose.mainClock.advanceTimeBy(PICKER_ENTER_MILLIS + 100L)
            val finalTop = node("color-picker").getUnclippedBoundsInRoot().top
            assertTrue("The picker enters from below", movingTop > finalTop)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        node("palette").performTouchInput { click(Offset(width * .69f, height * .77f)) }
        val hex = node("picker-hex").fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        assertNotEquals("#FFFFFF", hex)
        capture("picker")
        withLandscape { node("picker-hex").assertTextEquals(hex) }
        node("picker-hex").assertTextEquals(hex)
        node("picker-confirm").performScrollTo().performClick()
        node("color-custom").assertIsSelected().assertContentDescriptionContains("Свой цвет $hex")
        node("subject").assertTextContains("Компьютерная графика")
        node("description").assertTextContains("Подготовить палитру проекта")
        node("importance-HIGH").assertIsSelected()
        capture("color-returned")
        node("color-custom").performScrollTo().performTouchInput { longClick() }
        node("picker-hex").assertTextEquals(hex)
        node("palette").performTouchInput { click(Offset(width * .17f, height * .93f)) }
        node("picker-cancel").performScrollTo().performClick()
        node("color-custom").assertContentDescriptionContains("Свой цвет $hex")
    }

    private fun create(subject: String, description: String) {
        node("new-assignment").performClick()
        fill(subject, description)
        node("assignment-save").performScrollTo().performClick()
        waitForList()
        node("assignment-list").assertIsDisplayed()
    }

    private fun waitForList() {
        compose.waitUntil(7_000) { node("new-assignment").isDisplayed() }
    }

    private fun fill(subject: String, description: String) {
        node("subject").performScrollTo().performClick()
        waitForKeyboard(true)
        node("subject").performTextReplacement(subject)
        node("description").performScrollTo().performClick()
        node("description").performTextReplacement(description)
        compose.activityRule.scenario.onActivity {
            WindowCompat.getInsetsController(it.window, it.window.decorView).hide(WindowInsetsCompat.Type.ime())
        }
        waitForKeyboard(false)
    }

    private fun waitForKeyboard(visible: Boolean) {
        compose.waitUntil(7_000) {
            compose.runOnIdle {
                ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                    ?.isVisible(WindowInsetsCompat.Type.ime()) == visible
            }
        }
    }

    private fun idFor(subject: String): String {
        val card = SemanticsMatcher("assignment row with UUID") {
            val tag = it.config.getOrNull(SemanticsProperties.TestTag).orEmpty()
            tag.startsWith("assignment-") && AssignmentId.parse(tag.removePrefix("assignment-")) != null
        }
        return compose.onNode(card and hasAnyDescendant(hasText(subject)))
            .fetchSemanticsNode().config[SemanticsProperties.TestTag].removePrefix("assignment-")
    }

    private fun heightOf(id: String) = node("assignment-$id").getUnclippedBoundsInRoot().run { bottom - top }
    private fun node(tag: String) = compose.onNodeWithTag(tag)
    private fun pressBack() = InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

    private fun withLandscape(check: () -> Unit) {
        compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        try {
            compose.waitUntil(8_000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
            check()
        } finally {
            compose.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            compose.waitUntil(8_000) { compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT }
        }
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("hw4Screenshots") != "true") return
        compose.waitForIdle()
        SystemClock.sleep(650)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.filesDir, "hw4-evidence").apply { mkdirs() }
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(directory, "$name.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
    }
}
