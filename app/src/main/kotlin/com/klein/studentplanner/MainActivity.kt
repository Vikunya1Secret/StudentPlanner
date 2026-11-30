package com.klein.studentplanner

import android.os.Bundle
import android.os.Trace
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.storage.FileStorage
import java.io.File
import java.io.IOException

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Log.i(TAG, "onCreate")
        Trace.beginSection("StudentPlanner.loadAssignments")
        val count = try {
            loadAssignments()
        } catch (_: IOException) {
            // FileStorage logs the original exception. Present a recoverable status on screen.
            null
        } finally {
            Trace.endSection()
        }
        setContent { PlannerStartScreen(count) }
    }

    override fun onDestroy() {
        Log.i(TAG, "onDestroy changingConfiguration=$isChangingConfigurations")
        super.onDestroy()
    }

    private fun loadAssignments(): Int {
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
        return storage.assignments.size
    }

    private companion object {
        const val TAG = "PlannerActivity"
    }
}

@Composable
private fun PlannerStartScreen(count: Int?) {
    MaterialTheme(colorScheme = lightColorScheme(
        primary = Color(0xFF164B42),
        background = Color(0xFFF3F8F5),
        onBackground = Color(0xFF172E28),
    )) {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.safeDrawingPadding().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
                Text(
                    stringResource(R.string.study_planner),
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    if (count == null) stringResource(R.string.storage_error)
                    else stringResource(R.string.stored_assignments, count),
                    modifier = Modifier.padding(top = 24.dp),
                    color = if (count == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
