package com.klein.studentplanner.data.room

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.klein.studentplanner.data.AssignmentChange
import com.klein.studentplanner.data.CachedAssignmentRepository
import com.klein.studentplanner.data.FakeAssignmentRemoteDataSource
import com.klein.studentplanner.data.FilePendingAssignmentChanges
import com.klein.studentplanner.data.PendingChange
import com.klein.studentplanner.data.RemoteOperation
import com.klein.studentplanner.data.WriteProgress
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.storage.ExpiredAssignmentException
import com.klein.studentplanner.storage.FileStorage
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomAssignmentLocalDataSourceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule val folder: TemporaryFolder = TemporaryFolder.builder().parentFolder(context.cacheDir).build()
    private val now = Instant.parse("2026-12-08T10:00:00Z")

    @Test
    fun crudReopenAndSnapshotReplacementPreserveAllFieldsWithoutDuplicates() = withDatabase {
        val first = assignment("Математика", Importance.LOW).copy(
            color = AssignmentColor(0x102030), deadline = now.plusSeconds(600), isDone = true,
        )
        val second = assignment("История", Importance.HIGH)
        assertEquals(listOf(first, second), source.saveAll(listOf(first, second)).assignments)
        assertEquals(first, source.getById(first.uid))
        val edit = first.copy(text = "Решить ещё одну задачу", isDone = false)
        assertEquals(listOf(edit, second), source.save(edit).assignments)
        assertEquals(listOf(edit, second), source.save(edit).assignments)
        val third = assignment("Геометрия", Importance.NORMAL)
        assertEquals(listOf(third, edit, second), source.save(third).assignments)
        assertEquals(listOf(third, edit, second), reopen().loadAll().assignments)
        assertEquals(listOf(third, second), source.delete(edit.uid).assignments)
        assertNull(source.getById(edit.uid))
        assertEquals(listOf(second), source.saveAll(listOf(second)).assignments)
        assertTrue(source.saveAll(emptyList()).assignments.isEmpty())
        assertTrue(reopen().loadAll().assignments.isEmpty())
    }

    @Test
    fun roomInvalidationPublishesNewSnapshotsAfterDirectDaoChanges() = withDatabase {
        val initial = source.loadAll()
        val entry = assignment("Литература", Importance.HIGH)
        coroutineScope {
            val changed = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(5_000) { source.observe().first { it.assignments == listOf(entry) } }
            }
            database.assignments().upsert(entry.toEntity(0))
            val observed = changed.await()
            assertTrue(observed.revision > initial.revision)
            val removed = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(5_000) { source.observe().first { it.assignments.isEmpty() } }
            }
            database.assignments().delete(entry.uid.toString())
            assertTrue(removed.await().revision > observed.revision)
        }
    }

    @Test
    fun failingSnapshotReplacementRollsBackDeletesAndPartialInserts() = withDatabase {
        val original = assignment("Исходное задание", Importance.LOW)
        source.save(original)
        val raw = database.openHelper.writableDatabase
        raw.execSQL(
            """CREATE TRIGGER reject_snapshot BEFORE INSERT ON assignments
               WHEN NEW.subject = 'Отклонить'
               BEGIN SELECT RAISE(ABORT, 'test snapshot failure'); END""",
        )
        val candidate = assignment("Первая вставка", Importance.NORMAL)
        val failure = runCatching {
            source.saveAll(listOf(candidate, assignment("Отклонить", Importance.HIGH)))
        }.exceptionOrNull()
        assertTrue(failure is IOException)
        assertEquals(listOf(original), source.loadAll().assignments)
        assertNull(source.getById(candidate.uid))
    }

    @Test
    fun concurrentWritesAndCompletionUpdatesKeepEveryUuid() = withDatabase {
        val entries = (1..8).map { assignment("Практика $it", Importance.NORMAL) }
        coroutineScope { entries.map { async { source.save(it) } }.awaitAll() }
        coroutineScope { entries.map { async { source.setDone(it.uid, true) } }.awaitAll() }
        assertEquals(entries.map { it.copy(isDone = true) }.toSet(), reopen().loadAll().assignments.toSet())
    }

    @Test
    fun importPreservesFieldsAndEmptyRoomIsNotRepopulatedFromLegacyFile() = withDatabase {
        val original = listOf(
            assignment("Русский язык", Importance.LOW).copy(color = AssignmentColor(0x123456)),
            assignment("Физика", Importance.NORMAL).copy(deadline = now.plusSeconds(60)),
            assignment("История", Importance.HIGH).copy(isDone = true),
        )
        FileStorage(clock).saveSnapshot(legacy, original)
        val originalFile = legacy.readText()
        assertEquals(original, source.loadAll().assignments)
        assertTrue(database.assignments().initialization(INITIALIZATION_ID)?.legacyFileFound == true)
        assertEquals(originalFile, legacy.readText())
        source.delete(original[0].uid)
        assertEquals(original.drop(1), reopen().loadAll().assignments)
        source.saveAll(emptyList())
        assertTrue(reopen().loadAll().assignments.isEmpty())
        assertEquals(originalFile, legacy.readText())
    }

    @Test
    fun firstLaunchAndExplicitlyEmptyLegacyFileAreDistinguished() = withDatabase {
        val sample = assignment("Демонстрационное задание", Importance.NORMAL)
        legacy.writeText("[]")
        assertTrue(local { listOf(sample) }.loadAll().assignments.isEmpty())
        assertEquals(true, database.assignments().initialization(INITIALIZATION_ID)?.legacyFileFound)
    }

    @Test
    fun missingLegacyFileCanSeedOnceAndEmptyDatabaseSurvivesRestart() = withDatabase {
        val sample = assignment("Демонстрационное задание", Importance.NORMAL)
        assertEquals(listOf(sample), local { listOf(sample) }.loadAll().assignments)
        assertEquals(false, database.assignments().initialization(INITIALIZATION_ID)?.legacyFileFound)
        source.saveAll(emptyList())
        reopen()
        assertTrue(local { error("Already initialized") }.loadAll().assignments.isEmpty())
        assertFalse(legacy.exists())
    }

    @Test
    fun dueAndExpiredTasksAreRemovedAndCannotBeConfirmed() = withDatabase {
        val expiry = now.plusSeconds(30)
        val expiring = assignment("Со сроком", Importance.NORMAL).copy(deadline = expiry)
        val permanent = assignment("Без срока", Importance.LOW)
        source.saveAll(listOf(expiring, permanent))
        clock.time = expiry.minusMillis(1)
        assertEquals(expiring, source.getById(expiring.uid))
        clock.time = expiry
        assertNull(source.getById(expiring.uid))
        assertTrue(runCatching { source.save(expiring) }.exceptionOrNull() is ExpiredAssignmentException)
        clock.time = expiry.plusMillis(1)
        assertEquals(listOf(permanent), reopen().loadAll().assignments)
    }

    @Test
    fun deadlineCrossedAfterInsertRollsBackInsteadOfConfirmingTheWrite() = withDatabase {
        val kept = assignment("Без срока", Importance.LOW)
        val deadline = now.plusSeconds(1)
        source.save(kept)
        clock.jumpAfter(reads = 4, to = deadline)
        val expiring = assignment("Истекает при записи", Importance.HIGH).copy(deadline = deadline)
        assertTrue(runCatching { source.save(expiring) }.exceptionOrNull() is ExpiredAssignmentException)
        assertEquals(listOf(kept), source.loadAll().assignments)
    }

    @Test
    fun migratedPendingEditsAndDeletesSurviveRemoteErrorAndRefresh() = withDatabase {
        val stale = assignment("Локальная правка", Importance.NORMAL)
        val localDraft = stale.copy(text = "Из JSON")
        val removed = assignment("Удалено", Importance.LOW)
        val remoteOnly = assignment("Данные сервера", Importance.HIGH)
        FileStorage(clock).saveSnapshot(legacy, listOf(localDraft))
        val pending = FilePendingAssignmentChanges(folder.root.resolve("pending-sync.txt"), Dispatchers.IO)
        pending.write(mapOf(localDraft.uid to PendingChange.Save, removed.uid to PendingChange.Delete))
        val remote = FakeAssignmentRemoteDataSource(0, { it.operation == RemoteOperation.Upsert }, listOf(stale, removed, remoteOnly))
        var repository = CachedAssignmentRepository(source, remote, pending)
        assertEquals(listOf(localDraft), repository.load().assignments)
        assertTrue(repository.refreshFromBackend())
        assertEquals(listOf(localDraft, remoteOnly), repository.load().assignments)
        val updated = localDraft.copy(text = "Локальное изменение в Room")
        val results = repository.write(AssignmentChange.Save(updated)).toList()
        assertTrue(results.first() is WriteProgress.Persisted)
        assertEquals(WriteProgress.Synchronized(false), results.last())
        repository = CachedAssignmentRepository(reopen(), remote, pending)
        assertTrue(repository.refreshFromBackend())
        assertEquals(listOf(updated, remoteOnly), repository.load().assignments)
        assertEquals(mapOf(updated.uid to PendingChange.Save, removed.uid to PendingChange.Delete), pending.read())
    }

    private fun assignment(subject: String, importance: Importance) =
        Assignment(subject = subject, text = "Проверить задание", importance = importance)

    private fun withDatabase(block: suspend Fixture.() -> Unit): Unit = runBlocking {
        val fixture = Fixture()
        try {
            fixture.block()
        } finally {
            fixture.database.close()
            context.deleteDatabase(fixture.name)
        }
    }

    private inner class Fixture {
        val legacy: File = folder.root.resolve("assignments.json")
        val name = "room-integration-${UUID.randomUUID()}.db"
        val clock = AdjustableClock(now)
        var database = PlannerDatabase.open(context, name)
            private set
        var source = local()
            private set

        fun local(samples: () -> List<Assignment> = ::emptyList) =
            RoomAssignmentLocalDataSource(database, legacy, clock, Dispatchers.IO, samples)

        fun reopen(): RoomAssignmentLocalDataSource {
            database.close()
            database = PlannerDatabase.open(context, name)
            source = local()
            return source
        }
    }

    private class AdjustableClock(var time: Instant) : Clock() {
        private var remaining = 0
        private var jumpTo = Instant.EPOCH
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = fixed(time, zone)

        @Synchronized override fun instant(): Instant {
            if (remaining > 0 && --remaining == 0) time = jumpTo
            return time
        }

        fun jumpAfter(reads: Int, to: Instant) {
            remaining = reads
            jumpTo = to
        }
    }
}
