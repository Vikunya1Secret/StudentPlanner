package com.klein.studentplanner.data

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import kotlinx.coroutines.flow.Flow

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
