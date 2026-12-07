package com.klein.studentplanner

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.klein.studentplanner.storage.FileStorage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class ConcurrencyUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun cachedListStaysAvailableDuringRemoteLoadAndActivityRotation() {
        awaitList()
        node("remote-loading").assertIsDisplayed()
        withLandscape {
            node("assignment-list").assertIsDisplayed()
            node("new-assignment").assertIsDisplayed()
        }
        compose.waitUntil(7_000) { !node("remote-loading").isDisplayed() }
        node("new-assignment").assertIsDisplayed()
    }

    @Test
    fun firstNetworkFailureShowsOnceAfterLocalSaveAndKeepsRecordThroughRotation() {
        val subject = "Параллельные вычисления"
        val original = "Проверить результаты"
        val updated = "Модель проверена"
        awaitList()
        node("new-assignment").performClick()
        fill(subject, original)
        node("assignment-save").performScrollTo().performClick()
        awaitList()
        node("sync-snackbar").assertDoesNotExist()
        compose.onNodeWithText(subject).performClick()
        node("description").assertTextContains(original)
        node("assignment-back").performScrollTo().performClick()
        compose.waitUntil(7_000) { node("sync-snackbar").isDisplayed() }
        compose.onNodeWithText("Изменения сохранены на устройстве. Не удалось синхронизировать данные.").assertIsDisplayed()
        capture("snackbar")
        val source = compose.activity.application as PlannerTestApplication
        val file = source.fixture
        val id = FileStorage().let { storage ->
            storage.load(file)
            storage.assignments.single { it.subject == subject }.uid
        }

        withLandscape {
            node("sync-snackbar").assertDoesNotExist()
            compose.onNodeWithText(subject).assertIsDisplayed()
            capture("rotation")
        }
        node("sync-snackbar").assertDoesNotExist()
        compose.onNodeWithText(subject).assertIsDisplayed()
        capture("preserved")
        compose.onNodeWithText(subject).performClick()
        fill(subject, updated)
        node("assignment-save").performScrollTo().performClick()
        awaitList()
        compose.onNodeWithText(updated).assertIsDisplayed()
        val stored = FileStorage()
        stored.load(file)
        assertEquals(updated, stored.find(id)?.text)
        capture("updated")
    }

    @Test
    fun manualSyncSendsPendingEditAndKeepsLocalRecord() {
        val subject = "Сетевые протоколы"
        val description = "Проверить ревизию после восстановления связи"
        awaitList()
        val file = (compose.activity.application as PlannerTestApplication).fixture
        val journal = file.resolveSibling("pending-sync.txt")
        val previous = journal.readText()
        journal.writeText("")
        try {
            node("new-assignment").performClick()
            fill(subject, description)
            node("assignment-save").performScrollTo().performClick()
            compose.waitUntil(7_000) { node("sync-snackbar").isDisplayed() }
            val storage = FileStorage()
            storage.load(file)
            val id = storage.assignments.single { it.subject == subject }.uid
            assertTrue(journal.readLines().any { it == "$id Save" })
            capture("retry-pending")
            node("retry-network").performClick()
            node("remote-loading").assertIsDisplayed()
            compose.waitUntil(15_000) { !node("remote-loading").isDisplayed() }
            assertFalse(journal.readLines().any { it.startsWith("$id ") })
            compose.onNodeWithText(subject).assertIsDisplayed()
            compose.onNodeWithText(description).assertIsDisplayed()
            capture("retry-complete")
        } finally {
            journal.writeText(previous)
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun pastCalendarDayKeepsDraftAndShowsSpecificError() {
        awaitList()
        node("new-assignment").performClick()
        fill("Управление временем", "Не терять черновик")
        node("deadline-edit").performScrollTo().performClick()
        val today = LocalDate.now()
        val past = today.minusDays(1)
        if (past.month != today.month) {
            compose.onNodeWithContentDescription("Перейти к предыдущему месяцу").performClick()
        }
        val label = DatePickerDefaults.dateFormatter().formatDate(
            past.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            Locale.forLanguageTag("ru"),
            forContentDescription = true,
        )
        compose.onNodeWithText(requireNotNull(label)).performClick()
        node("deadline-confirm").performClick()
        node("assignment-save").performScrollTo().performClick()
        compose.waitUntil(7_000) { node("deadline-error").isDisplayed() }
        node("subject").assertTextContains("Управление временем")
        node("description").assertTextContains("Не терять черновик")
        node("editor").assertIsDisplayed()
        node("save-error").assertDoesNotExist()
        capture("expired-deadline")
    }

    private fun awaitList() {
        compose.waitUntil(7_000) { node("new-assignment").isDisplayed() }
    }

    private fun fill(subject: String, description: String) {
        node("subject").performScrollTo().performClick()
        compose.waitUntil(7_000) { keyboardVisible() }
        node("subject").performTextReplacement(subject)
        node("description").performScrollTo().performClick()
        node("description").performTextReplacement(description)
        compose.activityRule.scenario.onActivity {
            WindowCompat.getInsetsController(it.window, it.window.decorView).hide(WindowInsetsCompat.Type.ime())
        }
        compose.waitUntil(7_000) { !keyboardVisible() }
    }

    private fun keyboardVisible(): Boolean = compose.runOnIdle {
        ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
            ?.isVisible(WindowInsetsCompat.Type.ime()) == true
    }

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

    private fun node(tag: String) = compose.onNodeWithTag(tag)

    private fun capture(name: String) {
        val args = InstrumentationRegistry.getArguments()
        val destination = when {
            args.getString("hw7Screenshots") == "true" -> "hw7-evidence"
            args.getString("hw6Screenshots") == "true" -> "hw6-evidence"
            else -> return
        }
        compose.waitForIdle()
        SystemClock.sleep(350)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val directory = File(instrumentation.targetContext.filesDir, destination).apply { mkdirs() }
        val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(directory, "$name.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
    }
}
