package com.klein.studentplanner

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import com.google.gson.GsonBuilder
import com.google.gson.Strictness
import com.klein.studentplanner.data.AssignmentRemoteDataSource
import com.klein.studentplanner.data.network.RetrofitAssignmentRemoteDataSource
import com.klein.studentplanner.data.network.todoApi
import com.klein.studentplanner.data.network.todoHttpClient
import com.klein.studentplanner.data.room.PlannerDatabase
import com.klein.studentplanner.di.PlannerGraph
import com.klein.studentplanner.model.Assignment
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl

open class PlannerApplication : Application() {
    internal open val plannerFactory: ViewModelProvider.Factory by lazy { createPlannerFactory() }

    internal fun createPlannerFactory(): ViewModelProvider.Factory {
        val clock = Clock.systemUTC()
        return PlannerGraph(
            createDatabase(), assignmentFile(), clock, remote(clock), { initialAssignments(clock) }, applyRemoteSnapshot,
        ).viewModelFactory
    }

    internal open fun createDatabase() = PlannerDatabase.open(applicationContext)

    protected open fun assignmentFile(): File = filesDir.resolve("assignments.json")
    internal open fun initialAssignments(clock: Clock): List<Assignment> = emptyList()
    internal open val applyRemoteSnapshot: Boolean get() = true

    internal open fun remote(clock: Clock): AssignmentRemoteDataSource {
        val base = "https://hive.mrdekk.ru/todo/".toHttpUrl()
        val credential = filesDir.resolve("backend-token.txt")
        val client = todoHttpClient(base) {
            try {
                credential.readText()
            } catch (_: FileNotFoundException) {
                null
            }
        }
        val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()
        return RetrofitAssignmentRemoteDataSource(todoApi(base, client, gson), gson, clock) {
            withContext(Dispatchers.IO) { installationId }
        }
    }

    private val installationId: String by lazy {
        val preferences = getSharedPreferences("todo-installation", MODE_PRIVATE)
        preferences.getString("id", null) ?: UUID.randomUUID().toString().also {
            if (!preferences.edit().putString("id", it).commit()) throw IOException("Cannot store installation ID")
        }
    }
}
