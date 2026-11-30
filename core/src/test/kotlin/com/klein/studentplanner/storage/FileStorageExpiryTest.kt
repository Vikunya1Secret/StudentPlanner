package com.klein.studentplanner.storage

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.serialization.json
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class FileStorageExpiryTest {
    @get:Rule val folder: TemporaryFolder = TemporaryFolder()

    private val now = Instant.parse("2026-12-01T10:00:00Z")
    private val clock = MutableClock(now)
    private val storage = FileStorage(clock)

    @Test
    fun expirationStartsAtDeadlineAndIncludesCompletedAssignments() {
        val due = assignment("К сроку", now.plusMillis(1))
        val done = assignment("Выполнено", now.plusMillis(2)).copy(isDone = true)
        val undated = assignment("Без срока", null)
        val later = assignment("Позже", now.plusMillis(2))
        listOf(due, done, undated, later).forEach(storage::add)

        assertEquals(listOf(due, done, undated, later), storage.assignments)
        clock.current = now.plusMillis(1)
        assertNull(storage.find(due.uid))
        assertEquals(listOf(done, undated, later), storage.assignments)
        clock.current = now.plusMillis(3)
        assertFalse(storage.delete(done.uid))
        assertEquals(listOf(undated), storage.assignments)
        clock.current = now
        assertEquals(listOf(undated), storage.assignments)
    }

    @Test
    fun addingAnExpiredAssignmentDoesNotKeepItOrTheReplacedVersion() {
        val planned = assignment("Был срок в будущем", now.plusSeconds(5))
        storage.add(planned)
        storage.add(planned.copy(deadline = now.minusMillis(1)))

        clock.current = now.minusSeconds(1)
        assertTrue(storage.assignments.isEmpty())
    }

    @Test
    fun loadingFiltersAtAndAfterDeadlineAndSavingPersistsTheFilteredList() {
        val file = folder.newFile()
        val overdue = assignment("Просрочено", now.minusMillis(1)).copy(isDone = true)
        val atDeadline = assignment("Ровно сейчас", now)
        val future = assignment("Будущее", now.plusMillis(1))
        val undated = assignment("Без срока", null)
        val originalText = JSONArray(listOf(overdue.json, atDeadline.json, future.json, undated.json)).toString()
        file.writeText(originalText)

        assertEquals(LoadResult(true, 2, 0, 0, 2), storage.load(file))
        assertEquals(listOf(future, undated), storage.assignments)
        assertEquals(originalText, file.readText())
        clock.current = now.plusMillis(2)
        storage.save(file)

        val restarted = FileStorage(Clock.fixed(now.minusSeconds(1), ZoneOffset.UTC))
        assertEquals(LoadResult(true, 1, 0, 0, 0), restarted.load(file))
        assertEquals(listOf(undated), restarted.assignments)
    }

    @Test
    fun failedLoadPreservesStateButMissingFileObservesDeadline() {
        val expired = assignment("Время подошло", now.plusMillis(1))
        val undated = assignment("Без срока", null)
        storage.add(expired)
        storage.add(undated)
        clock.current = now.plusMillis(1)
        val corrupt = folder.newFile().apply { writeText("invalid") }

        assertThrows(IOException::class.java) { storage.load(corrupt) }
        clock.current = now
        assertEquals(listOf(expired, undated), storage.assignments)
        clock.current = now.plusMillis(1)
        assertEquals(LoadResult(false, 0, 0, 0, 1), storage.load(folder.root.resolve("missing.json")))
        assertEquals(listOf(undated), storage.assignments)
    }

    @Test
    fun validFileWithOnlyExpiredAssignmentsClearsPreviouslyLoadedData() {
        val previous = assignment("Прежнее состояние", null)
        storage.add(previous)
        val overdue = assignment("Просрочено", now.minusMillis(1))
        val file = folder.newFile().apply { writeText(JSONArray().put(overdue.json).toString()) }

        assertEquals(LoadResult(true, 0, 0, 0, 1), storage.load(file))
        assertTrue(storage.assignments.isEmpty())
    }

    private fun assignment(text: String, deadline: Instant?) =
        Assignment(text = text, subject = "История", importance = Importance.NORMAL, deadline = deadline)

    private class MutableClock(var current: Instant) : Clock() {
        override fun instant(): Instant = current
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = Clock.fixed(current, zone)
    }
}
