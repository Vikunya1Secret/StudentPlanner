package com.klein.studentplanner

import android.app.Application
import android.content.Context
import androidx.test.runner.AndroidJUnitRunner
import java.io.File
import java.nio.file.Files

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
}
