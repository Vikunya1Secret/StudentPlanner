package com.klein.studentplanner.di

import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.klein.studentplanner.data.AssignmentRemoteDataSource
import com.klein.studentplanner.data.CachedAssignmentRepository
import com.klein.studentplanner.data.room.PlannerDatabase
import com.klein.studentplanner.data.room.RoomAssignmentLocalDataSource
import com.klein.studentplanner.data.FilePendingAssignmentChanges
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.presentation.AssignmentStore
import com.klein.studentplanner.presentation.AssignmentViewModel
import java.io.File
import java.time.Clock
import kotlinx.coroutines.Dispatchers

/** Process-level composition root. The Activity receives only its ViewModel factory. */
internal class PlannerGraph(
    database: PlannerDatabase,
    file: File,
    clock: Clock,
    remote: AssignmentRemoteDataSource,
    samples: () -> List<Assignment>,
    applyRemoteSnapshot: Boolean,
) {
    private val local = RoomAssignmentLocalDataSource(database, file, clock, Dispatchers.IO, samples)
    private val pending = FilePendingAssignmentChanges(file.resolveSibling("pending-sync.txt"), Dispatchers.IO)
    private val repository = CachedAssignmentRepository(local, remote, pending, applyRemoteSnapshot)

    val viewModelFactory = viewModelFactory {
        initializer { AssignmentViewModel(AssignmentStore(repository, AssignmentId::generate, clock)) }
    }
}
