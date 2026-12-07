package com.klein.studentplanner

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File


@RunWith(AndroidJUnit4::class)
class StorageFailureTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun corruptLegacyFileShowsRetryAndRemainsUntouchedUntilRecovery() = withFixture { app ->
        val file = app.fixture
        val corrupt = "[неповреждать_исходные_байты"
        file.writeText(corrupt)
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitUntil(7_000) { node("load-error").isDisplayed() }
            assertEquals(corrupt, file.readText())
            assertFalse(app.isInitialized())
            assertTrue(app.storedAssignments().isEmpty())
            node("new-assignment").assertDoesNotExist()
            capture("load-error")
            file.writeText("[]")
            node("retry-load").performClick()
            compose.waitUntil(7_000) { node("list-empty").isDisplayed() }
            assertEquals("[]", file.readText())
            assertTrue(app.isInitialized())
            assertTrue(app.storedAssignments().isEmpty())
        }
    }

    @Test
    fun writeFailureKeepsDraftAcrossRecreationAndAllowsRetry() = withFixture { app ->
        val file = app.fixture
        file.writeText("[]")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.waitUntil(7_000) { node("new-assignment").isDisplayed() }
            node("new-assignment").performClick()
            node("subject").performTextReplacement("Теория графов")
            node("description").performTextReplacement("Проверить черновик")

            val db = app.database.openHelper.writableDatabase
            db.execSQL(
                """CREATE TRIGGER reject_test_write BEFORE INSERT ON assignments
                   BEGIN SELECT RAISE(ABORT, 'test write failure'); END""",
            )
            try {
                node("assignment-save").performScrollTo().performClick()
                compose.waitUntil(7_000) { node("save-error").isDisplayed() }
                assertEquals("[]", file.readText())
                assertTrue(app.storedAssignments().isEmpty())
                scenario.recreate()
                node("subject").assertTextContains("Теория графов")
                node("description").assertTextContains("Проверить черновик")
                node("save-error").assertIsDisplayed()
                capture("save-error")
            } finally {
                db.execSQL("DROP TRIGGER reject_test_write")
            }

            node("assignment-save").performScrollTo().performClick()
            compose.waitUntil(7_000) { node("new-assignment").isDisplayed() }
            compose.onNodeWithText("Теория графов").assertIsDisplayed()
            assertEquals("Проверить черновик", app.storedAssignments().single().text)
        }
    }

    private fun withFixture(test: (PlannerTestApplication) -> Unit) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PlannerTestApplication
        app.withFreshStorage { test(app) }
    }

    private fun node(tag: String) = compose.onNodeWithTag(tag)

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("hw5Screenshots") != "true") return
        compose.waitForIdle()
        SystemClock.sleep(750)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.filesDir, "hw5-evidence").apply { mkdirs() }
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(directory, "$name.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
    }
}
