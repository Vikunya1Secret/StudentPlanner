package com.klein.studentplanner.data

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.storage.FileStorage
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class AssignmentSnapshot(val revision: Long, val assignments: List<Assignment>)

internal interface AssignmentLocalDataSource {
    fun observe(): Flow<AssignmentSnapshot>
    suspend fun loadAll(): AssignmentSnapshot
    suspend fun saveAll(assignments: List<Assignment>): AssignmentSnapshot
    suspend fun getById(id: AssignmentId): Assignment?
    suspend fun save(assignment: Assignment): AssignmentSnapshot
    suspend fun delete(id: AssignmentId): AssignmentSnapshot
    suspend fun setDone(id: AssignmentId, done: Boolean): AssignmentSnapshot
}

internal class FileAssignmentLocalDataSource(
    private val storage: FileStorage,
    private val file: File,
    private val io: CoroutineDispatcher,
    private val samples: () -> List<Assignment>,
) : AssignmentLocalDataSource {
    private val mutex = Mutex()
    private val snapshots = MutableStateFlow<AssignmentSnapshot?>(null)

    override fun observe(): Flow<AssignmentSnapshot> = snapshots.filterNotNull()

    override suspend fun loadAll(): AssignmentSnapshot = access {
        publish(read())
    }

    override suspend fun getById(id: AssignmentId): Assignment? =
        loadAll().assignments.firstOrNull { it.uid == id }

    override suspend fun saveAll(assignments: List<Assignment>): AssignmentSnapshot =
        change { assignments }

    override suspend fun save(assignment: Assignment): AssignmentSnapshot = change(assignment.uid) { entries ->
        if (entries.any { it.uid == assignment.uid }) {
            entries.map { if (it.uid == assignment.uid) assignment else it }
        } else {
            listOf(assignment) + entries
        }
    }

    override suspend fun delete(id: AssignmentId): AssignmentSnapshot =
        change { entries -> entries.filterNot { it.uid == id } }

    override suspend fun setDone(id: AssignmentId, done: Boolean): AssignmentSnapshot = change(id) { entries ->
        if (entries.none { it.uid == id }) throw IOException("Assignment is unavailable")
        entries.map { if (it.uid == id) it.copy(isDone = done) else it }
    }

    private suspend fun change(
        requiredId: AssignmentId? = null,
        transform: (List<Assignment>) -> List<Assignment>,
    ): AssignmentSnapshot = access {
        val updated = transform(read())
        currentCoroutineContext().ensureActive()
        // A started synchronous write and publication complete under the same lock.
        publish(storage.saveSnapshot(file, updated, requiredId))
    }

    private suspend fun read(): List<Assignment> {
        if (storage.load(file).fileFound) return storage.assignments
        if (snapshots.value != null) throw IOException("Previously loaded assignment file is missing")
        currentCoroutineContext().ensureActive()
        return publish(storage.saveSnapshot(file, samples())).assignments
    }

    private fun publish(assignments: List<Assignment>): AssignmentSnapshot {
        val prior = snapshots.value
        if (prior?.assignments == assignments) return prior
        return AssignmentSnapshot((prior?.revision ?: 0) + 1, assignments).also { snapshots.value = it }
    }

    private suspend fun <T> access(block: suspend () -> T): T = withContext(io) {
        mutex.withLock { block() }
    }
}
