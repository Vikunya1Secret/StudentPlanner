package com.klein.studentplanner.di

import android.content.res.Resources
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.klein.studentplanner.R
import com.klein.studentplanner.data.CachedAssignmentRepository
import com.klein.studentplanner.data.FakeAssignmentRemoteDataSource
import com.klein.studentplanner.data.FileAssignmentLocalDataSource
import com.klein.studentplanner.data.RemoteOperation
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.presentation.AssignmentStore
import com.klein.studentplanner.presentation.AssignmentViewModel
import com.klein.studentplanner.presentation.deadlineAtEndOf
import com.klein.studentplanner.storage.FileStorage
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers

/** Process-level composition root. The Activity receives only its ViewModel factory. */
internal class PlannerGraph(file: File, resources: Resources) {
    private val clock = Clock.systemUTC()
    private val storage = FileStorage(clock)
    private val local = FileAssignmentLocalDataSource(storage, file, Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val deadline = deadlineAtEndOf(LocalDate.now(clock.withZone(zone)).plusDays(2), zone)
        listOf(
            Assignment(
                text = resources.getString(R.string.sample_assignment),
                subject = resources.getString(R.string.sample_subject),
                importance = Importance.NORMAL,
            ),
            Assignment(
                text = resources.getString(R.string.sample_math_assignment),
                subject = resources.getString(R.string.sample_math_subject),
                importance = Importance.HIGH,
                color = AssignmentColor(0xB9DDF7),
                deadline = deadline,
            ),
            Assignment(
                text = resources.getString(R.string.sample_lab_assignment),
                subject = resources.getString(R.string.sample_lab_subject),
                importance = Importance.LOW,
                color = AssignmentColor(0xBCE8D1),
                isDone = true,
            ),
        )
    }
    val viewModelFactory = viewModelFactory {
        initializer {
            val remote = FakeAssignmentRemoteDataSource(
                latencyMillis = 2_500,
                shouldFail = { it.operation == RemoteOperation.Upsert && (it.attempt - 1) % 4 == 0 },
            )
            val repository = CachedAssignmentRepository(local, remote)
            AssignmentViewModel(AssignmentStore(repository, AssignmentId::generate, clock))
        }
    }
}
