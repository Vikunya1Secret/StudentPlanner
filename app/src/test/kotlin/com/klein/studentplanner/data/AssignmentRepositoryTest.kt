package com.klein.studentplanner.data

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.storage.FileStorage
import java.io.IOException
import java.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class AssignmentRepositoryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun fakeRemoteWaitsAndReceivesIdsAndDeterministicFailurePolicy() = runTest {
        val calls = mutableListOf<RemoteCall>()
        val remote = FakeAssignmentRemoteDataSource(1000, { call ->
            calls += call
            call.operation == RemoteOperation.Upsert && call.attempt == 1
        })
        val assignment = item("Данные")
        val first = async {
            try { remote.upsert(assignment); false } catch (_: IOException) { true }
        }
        runCurrent()
        advanceTimeBy(999)
        assertFalse(first.isCompleted)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(first.await())
        remote.upsert(assignment)
        assertEquals(listOf(assignment), remote.loadAll())
        remote.delete(assignment.uid)
        assertTrue(remote.loadAll().isEmpty())
        assertEquals(
            listOf(
                RemoteCall(RemoteOperation.Upsert, assignment.uid, 1),
                RemoteCall(RemoteOperation.Upsert, assignment.uid, 2),
                RemoteCall(RemoteOperation.Load, null, 1),
                RemoteCall(RemoteOperation.Delete, assignment.uid, 1),
                RemoteCall(RemoteOperation.Load, null, 2),
            ), calls,
        )
    }

    @Test
    fun cancellationDuringRemoteDelayNeverReachesFailurePolicyOrMutatesRemote() = runTest {
        val calls = mutableListOf<RemoteOperation>()
        val assignment = item("Отменено")
        val remote = FakeAssignmentRemoteDataSource(1000, {
            calls += it.operation
            it.operation == RemoteOperation.Upsert
        })
        val sending = async { remote.upsert(assignment) }
        runCurrent()
        advanceTimeBy(300)
        sending.cancelAndJoin()
        assertTrue(sending.isCancelled)
        assertTrue(remote.loadAll().isEmpty())
        assertEquals(listOf(RemoteOperation.Load), calls)
    }

    @Test
    fun repositoryPublishesConfirmedFileBeforeRemoteAndKeepsItAfterIOException() = runTest {
        val file = folder.newFile().also { it.writeText("[]") }
        val local = FileAssignmentLocalDataSource(FileStorage(Clock.systemUTC()), file, StandardTestDispatcher(testScheduler), ::emptyList)
        val calls = mutableListOf<RemoteOperation>()
        val remote = FakeAssignmentRemoteDataSource(1000, {
            calls += it.operation
            it.operation == RemoteOperation.Upsert && it.attempt == 1
        })
        val repository = CachedAssignmentRepository(
            local, remote,
            FilePendingAssignmentChanges(folder.root.resolve("pending.txt"), StandardTestDispatcher(testScheduler)),
            applyRemoteSnapshot = false,
        )
        repository.load()
        val assignment = item("Локальная запись")
        val snapshots = async { repository.observeAssignments().take(3).toList() }
        val sent = async { repository.write(AssignmentChange.Save(assignment)).toList() }
        runCurrent()
        assertFalse(sent.isCompleted)
        assertEquals(assignment, repository.getAssignment(assignment.uid))
        assertEquals(listOf(assignment), repository.observeAssignments().first().assignments)
        assertEquals(WriteProgress.Synchronized(false), sent.await().last())
        assertEquals(listOf(assignment), local.loadAll().assignments)

        assertEquals(WriteProgress.Synchronized(true), repository.write(AssignmentChange.Delete(assignment.uid)).toList().last())
        assertEquals(listOf(emptyList(), listOf(assignment), emptyList()), snapshots.await().map { it.assignments })
        assertEquals(listOf(RemoteOperation.Upsert, RemoteOperation.Delete), calls)
        assertEquals("[]", file.readText())
    }

    @Test
    fun localIOExceptionSkipsNetworkAndStaleOrFailedRefreshCannotReplaceLocalData() = runTest {
        val file = folder.newFile().also { it.writeText("[]") }
        val local = FileAssignmentLocalDataSource(FileStorage(Clock.systemUTC()), file, StandardTestDispatcher(testScheduler), ::emptyList)
        val calls = mutableListOf<RemoteOperation>()
        val old = item("Устаревшая запись")
        val remote = FakeAssignmentRemoteDataSource(1000, {
            calls += it.operation
            it.operation == RemoteOperation.Load && it.attempt == 2
        }, initial = listOf(old))
        val repository = CachedAssignmentRepository(
            local, remote,
            FilePendingAssignmentChanges(folder.root.resolve("pending.txt"), StandardTestDispatcher(testScheduler)),
            applyRemoteSnapshot = false,
        )
        local.save(old)
        val refresh = async { repository.refreshFromBackend() }
        runCurrent()
        local.delete(old.uid)
        val edited = item("Новая правка")
        local.save(edited)
        assertTrue(refresh.await())
        assertEquals(listOf(edited), repository.observeAssignments().first().assignments)
        assertFalse(repository.refreshFromBackend())
        assertEquals(listOf(edited), local.loadAll().assignments)

        val corrupt = "[broken"
        file.writeText(corrupt)
        try {
            repository.write(AssignmentChange.Save(item("Не отправлять"))).toList()
            fail("Expected local IOException")
        } catch (_: IOException) {
            assertEquals(corrupt, file.readText())
        }
        assertEquals(listOf(RemoteOperation.Load, RemoteOperation.Load), calls)
        assertEquals(listOf(edited), repository.observeAssignments().first().assignments)
    }
}
