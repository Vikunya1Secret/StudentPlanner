package com.klein.studentplanner.data

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId

internal interface AssignmentRemoteDataSource {
    suspend fun loadAll(): List<Assignment>
    suspend fun upsert(assignment: Assignment)
    suspend fun delete(id: AssignmentId)
}
