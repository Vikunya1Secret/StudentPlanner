package com.klein.studentplanner

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.os.Trace
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.storage.FileStorage
import com.klein.studentplanner.ui.AssignmentDraft
import com.klein.studentplanner.ui.AssignmentEditor
import com.klein.studentplanner.ui.PlannerTheme
import java.io.File
import java.io.IOException
import java.util.Locale

class MainActivity : ComponentActivity() {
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
        Trace.beginSection("StudentPlanner.loadAssignments")
        val assignments = try {
            loadAssignments()
        } catch (_: IOException) {
            // FileStorage logs the original exception. Present a recoverable status on screen.
            null
        } finally {
            Trace.endSection()
        }
        setContent {
            PlannerTheme {
                AssignmentEditor(
                    initialDraft = AssignmentDraft.from(assignments?.firstOrNull()),
                    storageUnavailable = assignments == null,
                )
            }
        }
    }

    override fun onDestroy() {
        Log.i(TAG, "onDestroy changingConfiguration=$isChangingConfigurations")
        super.onDestroy()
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
            storage.save(file)
        }
        return storage.assignments
    }

    private companion object {
        const val TAG = "PlannerActivity"
    }
}
