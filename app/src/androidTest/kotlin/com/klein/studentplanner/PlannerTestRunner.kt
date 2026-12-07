package com.klein.studentplanner

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import com.klein.studentplanner.data.FakeAssignmentRemoteDataSource
import com.klein.studentplanner.data.RemoteOperation
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.presentation.deadlineAtEndOf
import java.io.File
import java.nio.file.Files
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

class PlannerTestRunner : AndroidJUnitRunner() {
    override fun newApplication(loader: ClassLoader, className: String, context: Context): Application =
        super.newApplication(loader, PlannerTestApplication::class.java.name, context)
}

class PlannerTestApplication : PlannerApplication() {
    internal val fixture: File by lazy {
        Files.createTempDirectory(cacheDir.toPath(), "planner-instrumentation-")
            .resolve("assignments.json").toFile()
    }

    override fun assignmentFile(): File = fixture
    override val applyRemoteSnapshot get() = false

    private val attempted = ConcurrentHashMap.newKeySet<AssignmentId>()

    override fun remote(clock: Clock) = FakeAssignmentRemoteDataSource(
        latencyMillis = 2_500,
        shouldFail = { it.operation == RemoteOperation.Upsert && it.id?.let(attempted::add) == true },
    )

    override fun initialAssignments(clock: Clock): List<Assignment> {
        val zone = ZoneId.systemDefault()
        val deadline = deadlineAtEndOf(LocalDate.now(clock.withZone(zone)).plusDays(2), zone)
        return listOf(
            Assignment(
                text = getString(R.string.sample_assignment),
                subject = getString(R.string.sample_subject),
                importance = Importance.NORMAL,
            ),
            Assignment(
                text = getString(R.string.sample_math_assignment),
                subject = getString(R.string.sample_math_subject),
                importance = Importance.HIGH,
                color = AssignmentColor(0xB9DDF7),
                deadline = deadline,
            ),
            Assignment(
                text = getString(R.string.sample_lab_assignment),
                subject = getString(R.string.sample_lab_subject),
                importance = Importance.LOW,
                color = AssignmentColor(0xBCE8D1),
                isDone = true,
            ),
        )
    }
}
