package com.klein.studentplanner

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.test.runner.AndroidJUnitRunner
import com.klein.studentplanner.data.FakeAssignmentRemoteDataSource
import com.klein.studentplanner.data.RemoteOperation
import com.klein.studentplanner.data.room.INITIALIZATION_ID
import com.klein.studentplanner.data.room.PlannerDatabase
import com.klein.studentplanner.data.room.toAssignment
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
import kotlinx.coroutines.runBlocking

class PlannerTestRunner : AndroidJUnitRunner() {
    override fun newApplication(loader: ClassLoader, className: String, context: Context): Application =
        super.newApplication(loader, PlannerTestApplication::class.java.name, context)
}

class PlannerTestApplication : PlannerApplication() {
    private inner class Fixture {
        private val folder = Files.createTempDirectory(cacheDir.toPath(), "planner-instrumentation-").toFile()
        val file = folder.resolve("assignments.json")
        val database by lazy { PlannerDatabase.open(applicationContext, "${folder.name}.db") }
        val factory by lazy { createPlannerFactory() }
    }

    private val sharedFixture by lazy { Fixture() }
    @Volatile private var isolatedFixture: Fixture? = null
    private val activeFixture get() = isolatedFixture ?: sharedFixture
    internal val fixture: File get() = activeFixture.file
    internal val database: PlannerDatabase get() = activeFixture.database

    override val plannerFactory: ViewModelProvider.Factory get() = activeFixture.factory
    override fun assignmentFile(): File = fixture
    override fun createDatabase(): PlannerDatabase = database

    internal fun storedAssignments(): List<Assignment> = runBlocking {
        database.assignments().loadAll().map { it.toAssignment() }
    }

    internal fun isInitialized(): Boolean = runBlocking {
        database.assignments().initialization(INITIALIZATION_ID) != null
    }

    internal fun withFreshStorage(test: () -> Unit) {
        check(isolatedFixture == null)
        val isolated = Fixture()
        isolatedFixture = isolated
        try {
            test()
        } finally {
            isolatedFixture = null
            isolated.database.close()
        }
    }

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
