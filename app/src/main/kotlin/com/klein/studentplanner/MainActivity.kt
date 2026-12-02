package com.klein.studentplanner

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.klein.studentplanner.presentation.AssignmentViewModel
import com.klein.studentplanner.ui.PlannerNavigation
import com.klein.studentplanner.ui.PlannerTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val planner by viewModels<AssignmentViewModel> {
        (application as PlannerApplication).plannerFactory
    }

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
        setContent {
            PlannerTheme { PlannerNavigation(state = { planner.state }, onAction = planner::dispatch) }
        }
    }

    override fun onDestroy() {
        Log.i(TAG, "onDestroy changingConfiguration=$isChangingConfigurations")
        super.onDestroy()
    }

    private companion object {
        const val TAG = "PlannerActivity"
    }
}
