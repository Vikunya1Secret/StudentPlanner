package com.klein.studentplanner

import android.app.Application
import com.klein.studentplanner.di.PlannerGraph
import java.io.File

open class PlannerApplication : Application() {
    internal val plannerFactory by lazy {
        PlannerGraph(assignmentFile(), resources).viewModelFactory
    }

    protected open fun assignmentFile(): File = filesDir.resolve("assignments.json")
}
