package com.klein.studentplanner.data

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.presentation.deadlineAtEndOf
import com.klein.studentplanner.serialization.json
import com.klein.studentplanner.storage.ExpiredAssignmentException
import com.klein.studentplanner.storage.FileStorage
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class FileAssignmentLocalDataSourceTest {
    @get:Rule val folder = TemporaryFolder()
    private val now = Instant.parse("2026-12-06T12:00:00Z")

    @Test
    fun firstLoadFullWriteAndRecordCrudLeaveEmptyArrayAcrossRestart() = runTest {
        val file = folder.root.resolve("assignments.json")
        val demo = item("Демонстрация")
        val io = StandardTestDispatcher(testScheduler)
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val cache = FileAssignmentLocalDataSource(FileStorage(clock), file, io) { listOf(demo) }
        assertEquals(listOf(demo), cache.loadAll().assignments)
        val first = item("Первый")
        val second = item("Второй")
        val snapshot = cache.saveAll(listOf(first, second))
        assertEquals(listOf(first, second), snapshot.assignments)
        assertEquals(snapshot, cache.observe().first())
        val edited = first.copy(text = "Правка")
        assertEquals(listOf(edited, second), cache.save(edited).assignments)
        assertEquals(edited, cache.getById(first.uid))
        assertEquals(listOf(edited, second.copy(isDone = true)), cache.setDone(second.uid, true).assignments)
        assertEquals(listOf(edited), cache.delete(second.uid).assignments)
        assertTrue(cache.delete(first.uid).assignments.isEmpty())
        assertNull(cache.getById(first.uid))
        assertEquals("[]", file.readText())
        val restarted = FileAssignmentLocalDataSource(FileStorage(clock), file, io) { error("Unexpected samples") }
        assertTrue(restarted.loadAll().assignments.isEmpty())
    }

    @Test
    fun concurrentInsertAndUpdateDoNotLoseIndependentRecords() = runTest {
        val io = StandardTestDispatcher(testScheduler)
        val cache = FileAssignmentLocalDataSource(
            FileStorage(Clock.fixed(now, ZoneOffset.UTC)), folder.newFile().also { it.writeText("[]") }, io, ::emptyList,
        )
        val records = (1..15).map { item("Запись $it") }
        val created = records.map { async { cache.save(it) } }.awaitAll()
        assertEquals((1L..15L).toList(), created.map { it.revision }.sorted())
        records.map { async { cache.setDone(it.uid, true) } }.awaitAll()
        val observed = cache.observe().first()
        assertEquals(records.map { it.uid }.toSet(), observed.assignments.map { it.uid }.toSet())
        assertTrue(observed.assignments.all { it.isDone })
        assertEquals(observed, cache.loadAll())
        println("concurrent saves=15, distinct persisted IDs=15; concurrent completion flags=15")
    }

    @Test
    fun fileErrorsPreserveLastSnapshotAndBytes() = runTest {
        val file = folder.newFile().also { it.writeText("[]") }
        val cache = FileAssignmentLocalDataSource(
            FileStorage(Clock.fixed(now, ZoneOffset.UTC)), file, StandardTestDispatcher(testScheduler), ::emptyList,
        )
        val known = cache.save(item("Запись"))
        val corrupt = "[invalid"
        file.writeText(corrupt)
        assertTrue(failure { cache.loadAll() } is IOException)
        assertTrue(failure { cache.save(item("Новая")) } is IOException)
        assertEquals(corrupt, file.readText())
        assertEquals(known, cache.observe().first())
        file.writeText("[${known.assignments.single().json},42]")
        assertEquals(known, cache.loadAll())
    }

    @Test
    fun cancellationAfterWriteStartsKeepsCommittedFileAndObservableSnapshotConsistent() = runTest {
        val file = folder.newFile().also { it.writeText("[]") }
        val clock = TestClock(now)
        val cache = FileAssignmentLocalDataSource(FileStorage(clock), file, StandardTestDispatcher(testScheduler), ::emptyList)
        cache.loadAll()
        val candidate = item("Записано").copy(deadline = now.plusSeconds(60))
        val job = launch { cache.save(candidate) }
        // load/assignments, staging, then the final pre-replace check.
        clock.onRead = { if (it == 4) job.cancel() }
        runCurrent()
        assertTrue(job.isCancelled)
        clock.onRead = {}
        val persisted = cache.observe().first()
        assertEquals(listOf(candidate), persisted.assignments)
        assertEquals(persisted, cache.loadAll())
        assertTrue(file.readText().contains(candidate.uid.toString()))
        println("cancelled caller, committed disk snapshot and published revision agree")
    }

    @Test
    fun pastDayIsRejectedAndCurrentAndFutureDaysPersistWithLocalDaySemantics() = runTest {
        val zone = ZoneId.of("Asia/Qyzylorda")
        val day = LocalDate.of(2026, 12, 6)
        val clock = TestClock(now)
        val file = folder.newFile().also { it.writeText("[]") }
        val cache = FileAssignmentLocalDataSource(FileStorage(clock), file, StandardTestDispatcher(testScheduler), ::emptyList)
        assertTrue(failure { cache.save(item("Вчера").copy(deadline = deadlineAtEndOf(day.minusDays(1), zone))) } is ExpiredAssignmentException)
        assertEquals("[]", file.readText())
        val today = item("Сегодня").copy(deadline = deadlineAtEndOf(day, zone))
        val tomorrow = item("Завтра").copy(deadline = deadlineAtEndOf(day.plusDays(1), zone))
        cache.save(today)
        assertEquals(listOf(tomorrow, today), cache.save(tomorrow).assignments)
        clock.onRead = { clock.now = requireNotNull(today.deadline) }
        assertEquals(listOf(tomorrow), cache.loadAll().assignments)
    }

    @Test
    fun deadlineCrossedDuringWriteRejectsReplacementAndLeavesOldFile() = runTest {
        val clock = TestClock(now)
        val file = folder.newFile().also { it.writeText("[]") }
        val cache = FileAssignmentLocalDataSource(FileStorage(clock), file, StandardTestDispatcher(testScheduler), ::emptyList)
        val before = cache.loadAll()
        val deadline = now.plusMillis(1)
        clock.onRead = { if (it == 4) clock.now = deadline }
        val failure = failure { cache.save(item("На границе").copy(deadline = deadline)) }
        assertTrue(failure is ExpiredAssignmentException)
        assertEquals("[]", file.readText())
        assertEquals(before, cache.observe().first())
        assertEquals(listOf(file.name), folder.root.list()?.toList())
        println("deadline crossed immediately before atomic replacement; original bytes unchanged")
    }

    private suspend fun failure(operation: suspend () -> Unit): IOException? = try {
        operation()
        null
    } catch (error: IOException) {
        error
    }

    private class TestClock(var now: Instant) : Clock() {
        private var reads = 0
        var onRead: (Int) -> Unit = {}
            set(value) {
                reads = 0
                field = value
            }

        override fun instant(): Instant {
            onRead(++reads)
            return now
        }

        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = fixed(now, zone)
    }
}

internal fun item(text: String): Assignment = Assignment(text = text, subject = "Физика", importance = Importance.NORMAL)
