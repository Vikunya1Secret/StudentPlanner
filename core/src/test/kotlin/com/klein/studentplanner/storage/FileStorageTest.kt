package com.klein.studentplanner.storage

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.serialization.json
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class FileStorageTest {
    @get:Rule val folder: TemporaryFolder = TemporaryFolder()

    private val clock = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)
    private val storage = FileStorage(clock)

    @Test
    fun addsReplacesFindsAndDeletesByUid() {
        val first = assignment("Первое")
        val second = assignment("Второе")
        val updated = first.copy(isDone = true)
        storage.add(first)
        storage.add(second)
        storage.add(updated)

        assertEquals(listOf(updated, second), storage.assignments)
        assertEquals(updated, storage.find(first.uid))
        assertTrue(storage.delete(first.uid))
        assertFalse(storage.delete(first.uid))
        assertNull(storage.find(first.uid))
        assertEquals(listOf(second), storage.assignments)
    }

    @Test
    fun snapshotsAreUnmodifiableAndIndependentOfLaterChanges() {
        val first = assignment("Первое")
        storage.add(first)
        val snapshot = storage.assignments

        assertThrows(UnsupportedOperationException::class.java) { (snapshot as MutableList<Assignment>).clear() }
        storage.add(first.copy(text = "Изменено"))
        assertEquals(listOf(first), snapshot)
        assertEquals("Изменено", storage.find(first.uid)?.text)
    }

    @Test
    fun savesUtf8AndReplacesExistingFileThenLoadsInNewInstance() {
        val file = folder.newFile("задания.json")
        file.writeText("[]")
        val first = assignment("Прочитать 📚\nглаву\u0000").copy(
            color = AssignmentColor(0x001234),
            deadline = Instant.ofEpochMilli(123),
        )
        val second = assignment("Подготовиться").copy(importance = Importance.HIGH, isDone = true)
        storage.add(first)
        storage.add(second)
        storage.save(file)

        assertTrue(file.readText(Charsets.UTF_8).contains("Прочитать"))
        val restored = FileStorage(clock)
        assertEquals(LoadResult(true, 2, 0, 0, 0), restored.load(file))
        assertEquals(listOf(first, second), restored.assignments)
        assertArrayEquals(arrayOf("задания.json"), folder.root.list())
    }

    @Test
    fun missingFileKeepsCurrentDataWhileAnEmptyArrayClearsIt() {
        val file = folder.root.resolve("new.json")
        val original = assignment("Останется в памяти")
        assertEquals(LoadResult(false, 0, 0, 0, 0), storage.load(file))
        storage.add(original)
        assertEquals(LoadResult(false, 0, 0, 0, 0), storage.load(file))
        assertEquals(listOf(original), storage.assignments)
        assertFalse(file.exists())

        FileStorage(clock).save(file)
        assertEquals("[]", file.readText())
        assertEquals(LoadResult(true, 0, 0, 0, 0), storage.load(file))
        assertTrue(storage.assignments.isEmpty())
    }

    @Test
    fun validRecordsLoadDespiteBadEntriesAndLastValidDuplicateWins() {
        val file = folder.newFile()
        val first = assignment("Первая версия")
        val last = first.copy(text = "Последняя версия")
        val other = assignment("Другой UID")
        val input = JSONArray()
            .put(first.json)
            .put(JSONObject.NULL)
            .put(other.json)
            .put(last.json)
            .put(first.json.put("isDone", "false"))
            .put("not an object")
        file.writeText(input.toString())
        storage.add(assignment("Старое состояние"))

        assertEquals(LoadResult(true, 2, 3, 1, 0), storage.load(file))
        assertEquals(listOf(last, other), storage.assignments)
    }

    @Test
    fun rejectsInvalidDocumentsWithoutReplacingState() {
        val file = folder.newFile()
        val existing = assignment("Сохранить в памяти")
        storage.add(existing)
        val validRecord = assignment("Корректная запись").json.toString()
        val invalidDocuments = listOf(
            "", "{}", "[", "[{},null]",
            "[$validRecord] trailing", "[$validRecord,]", "[$validRecord,{'uid':'bad'}]",
            "[$validRecord]\u0000trailing", "[$validRecord]\u000B",
        )
        for (text in invalidDocuments) {
            file.writeText(text)
            assertThrows(text, IOException::class.java) { storage.load(file) }
            assertEquals(text, listOf(existing), storage.assignments)
            assertEquals(text, file.readText())
        }
    }

    @Test
    fun ioFailuresDuringLoadPreserveCurrentState() {
        val corrupt = folder.newFile()
        corrupt.writeBytes(byteArrayOf(0x5B, 0xC3.toByte(), 0x5D))
        val existing = assignment("Сохранить в памяти")
        storage.add(existing)

        assertThrows(IOException::class.java) { storage.load(corrupt) }
        assertThrows(IOException::class.java) { storage.load(folder.newFolder()) }
        assertEquals(listOf(existing), storage.assignments)
    }

    @Test
    fun failedSaveKeepsTargetAndCleansTemporaryFile() {
        val target = folder.newFolder("occupied.json")
        val child = target.resolve("existing.txt").apply { writeText("existing data") }
        val existing = assignment("Останется в памяти")
        storage.add(existing)

        assertThrows(IOException::class.java) { storage.save(target) }
        assertEquals("existing data", child.readText())
        assertArrayEquals(arrayOf("occupied.json"), folder.root.list())
        assertEquals(listOf(existing), storage.assignments)
    }

    private fun assignment(text: String) = Assignment(text = text, subject = "История", importance = Importance.NORMAL)
}
