package com.klein.studentplanner.data

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

internal sealed interface AssignmentChange {
    data class Save(val assignment: Assignment) : AssignmentChange
    data class Delete(val id: AssignmentId) : AssignmentChange
    data class SetDone(val id: AssignmentId, val done: Boolean) : AssignmentChange
}

internal sealed interface WriteProgress {
    data class Persisted(val snapshot: AssignmentSnapshot) : WriteProgress
    data class Synchronized(val successful: Boolean) : WriteProgress
}

internal interface AssignmentRepository {
    fun observeAssignments(): Flow<AssignmentSnapshot>
    suspend fun load(): AssignmentSnapshot
    suspend fun getAssignment(id: AssignmentId): Assignment?
    fun write(change: AssignmentChange): Flow<WriteProgress>
    suspend fun refreshFromBackend(): Boolean
}

internal class CachedAssignmentRepository(
    private val local: AssignmentLocalDataSource,
    private val remote: AssignmentRemoteDataSource,
) : AssignmentRepository {
    override fun observeAssignments(): Flow<AssignmentSnapshot> = local.observe()
    override suspend fun load(): AssignmentSnapshot = local.loadAll()
    override suspend fun getAssignment(id: AssignmentId): Assignment? = local.getById(id)

    override fun write(change: AssignmentChange): Flow<WriteProgress> = flow {
        val snapshot = persist(change)
        emit(WriteProgress.Persisted(snapshot))
        emit(WriteProgress.Synchronized(network {
            when (change) {
                is AssignmentChange.Save -> remote.upsert(snapshot.assignments.first { it.uid == change.assignment.uid })
                is AssignmentChange.Delete -> remote.delete(change.id)
                is AssignmentChange.SetDone -> remote.upsert(snapshot.assignments.first { it.uid == change.id })
            }
        }))
    }

    private suspend fun persist(change: AssignmentChange): AssignmentSnapshot = when (change) {
        is AssignmentChange.Save -> local.save(change.assignment)
        is AssignmentChange.Delete -> local.delete(change.id)
        is AssignmentChange.SetDone -> local.setDone(change.id, change.done)
    }

    // The backend stub is diagnostic at this stage. Its result has no authority over local records.
    override suspend fun refreshFromBackend(): Boolean = network { remote.loadAll() }

    private suspend fun network(request: suspend () -> Unit): Boolean = try {
        request()
        true
    } catch (_: IOException) {
        false
    }
}
