package com.klein.studentplanner

import android.graphics.drawable.AdaptiveIconDrawable
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.serialization.json
import com.klein.studentplanner.serialization.parse
import com.klein.studentplanner.storage.FileStorage
import com.klein.studentplanner.storage.LoadResult
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class StorageIntegrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule val folder: TemporaryFolder = TemporaryFolder.builder()
        .parentFolder(context.filesDir)
        .assureDeletion()
        .build()

    private val now = Instant.parse("2026-12-01T10:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)

    @Test
    fun nativeJsonAndInternalFileSupportCrudAndExpiry() {
        val file = folder.root.resolve("integration.json")
        val assignment = assignment("Проверка 📚").copy(color = AssignmentColor(0x001234))
        val edited = assignment.copy(isDone = true)
        val expiring = assignment("Истекает").copy(deadline = now, isDone = true)
        val beforeDeadline = FileStorage(Clock.fixed(now.minusMillis(1), ZoneOffset.UTC))

        assertThrows(ClassNotFoundException::class.java) { Class.forName("org.json.JSONParserConfiguration") }
        assertEquals(assignment, Assignment.parse(JSONObject(assignment.json.toString())))
        assertEquals(LoadResult(false, 0, 0, 0, 0), beforeDeadline.load(file))
        beforeDeadline.add(assignment)
        beforeDeadline.add(edited)
        beforeDeadline.add(expiring)
        beforeDeadline.save(file)
        assertTrue(file.isFile)
        assertTrue(file.readText().contains("Проверка"))

        val restored = FileStorage(clock)
        assertEquals(LoadResult(true, 1, 0, 0, 1), restored.load(file))
        assertEquals(edited, restored.find(assignment.uid))
        assertNull(restored.find(expiring.uid))
        assertTrue(restored.delete(assignment.uid))
        restored.save(file)
        assertEquals("[]", file.readText())
        assertTrue(folder.root.list()?.contentEquals(arrayOf("integration.json")) == true)
    }

    @Test
    fun strictFileParserPreservesStateOnAndroid() {
        val file = folder.newFile()
        val first = assignment("Начальная запись")
        val update = first.copy(isDone = true)
        val storage = FileStorage(clock)
        val wrongType = first.json.put("isDone", "true")
        val wrongNumber = first.json.toString().dropLast(1) + ",\"deadline\":1.0}"
        file.writeText("[${first.json},$wrongType,$wrongNumber,${update.json}]")
        assertEquals(LoadResult(true, 1, 2, 1, 0), storage.load(file))

        for (invalid in listOf("[${first.json},]", "[${first.json}]\u0000trailing", "[${first.json}] true")) {
            file.writeText(invalid)
            assertThrows(IOException::class.java) { storage.load(file) }
            assertEquals(listOf(update), storage.assignments)
        }
        assertThrows(IOException::class.java) { storage.save(folder.root.resolve("missing/target.json")) }
    }

    @Test
    fun mainActivityHasExpectedResourcesAndRecreatesWithSameFile() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val stored = (context.applicationContext as PlannerTestApplication).fixture
            val timeout = SystemClock.elapsedRealtime() + 5_000
            while (!stored.isFile && SystemClock.elapsedRealtime() < timeout) SystemClock.sleep(10)
            scenario.onActivity { activity ->
                assertEquals("StudentPlanner", activity.getString(R.string.app_name))
                assertTrue(context.packageManager.getApplicationIcon(context.applicationInfo) is AdaptiveIconDrawable)
                assertTrue(stored.isFile)
            }
            val before = stored.readText()
            scenario.recreate()
            scenario.onActivity { activity ->
                assertFalse(activity.isFinishing)
                assertEquals(before, stored.readText())
                assertTrue(FileStorage(clock).load(stored).fileFound)
            }
        }
    }

    private fun assignment(text: String) = Assignment(text = text, subject = "Учебный план", importance = Importance.HIGH)
}
