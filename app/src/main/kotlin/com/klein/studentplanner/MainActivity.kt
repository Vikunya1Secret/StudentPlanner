package com.klein.studentplanner

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.Trace
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.storage.FileStorage
import com.klein.studentplanner.ui.AssignmentSession
import com.klein.studentplanner.ui.PlannerNavigation
import com.klein.studentplanner.ui.datePickerDeadline
import com.klein.studentplanner.ui.datePickerMillis
import com.klein.studentplanner.ui.PlannerTheme
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val session by viewModels<AssignmentSession>()

    override fun attachBaseContext(newBase: Context) {
        // Use the app's language for platform and Material calendar strings as well.
        val configuration = Configuration().apply { setLocale(Locale.forLanguageTag("ru")) }
        super.attachBaseContext(newBase.createConfigurationContext(configuration))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Log.i(TAG, "onCreate")
        session.initialize(::loadInitialAssignments)
        setContent {
            PlannerTheme { PlannerNavigation(session) }
        }
    }

    override fun onDestroy() {
        Log.i(TAG, "onDestroy changingConfiguration=$isChangingConfigurations")
        super.onDestroy()
    }

    private fun loadInitialAssignments(): List<Assignment>? {
        Trace.beginSection("StudentPlanner.loadAssignments")
        return try {
            loadAssignments()
        } catch (_: IOException) {
            // FileStorage logs the original exception.
            null
        } finally {
            Trace.endSection()
        }
    }

    private fun loadAssignments(): List<Assignment> {
        val storage = FileStorage()
        val file = File(filesDir, "assignments.json")
        if (!storage.load(file).fileFound) {
            storage.add(Assignment(
                text = getString(R.string.sample_assignment),
                subject = getString(R.string.sample_subject),
                importance = Importance.NORMAL,
            ))
            val zone = ZoneId.systemDefault()
            val mathDate = LocalDate.now(zone).plusDays(2)
            storage.add(Assignment(
                text = getString(R.string.sample_math_assignment),
                subject = getString(R.string.sample_math_subject),
                importance = Importance.HIGH,
                color = AssignmentColor(0xB9DDF7),
                deadline = datePickerDeadline(datePickerMillis(mathDate), zone),
            ))
            storage.add(Assignment(
                text = getString(R.string.sample_lab_assignment),
                subject = getString(R.string.sample_lab_subject),
                importance = Importance.LOW,
                color = AssignmentColor(0xBCE8D1),
                isDone = true,
            ))
            storage.save(file)
        }
        return storage.assignments
    }

    private companion object {
        const val TAG = "PlannerActivity"
    }
}
