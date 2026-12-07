package com.klein.studentplanner.ui

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.klein.studentplanner.R
import com.klein.studentplanner.presentation.AssignmentAction
import com.klein.studentplanner.presentation.AssignmentEvent
import com.klein.studentplanner.presentation.AssignmentListState
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

@Composable
internal fun PlannerScreen(
    state: StateFlow<AssignmentListState>,
    events: Flow<AssignmentEvent>,
    onAction: (AssignmentAction.UserAction) -> Unit,
) {
    val screen = state.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resources = LocalResources.current
    LaunchedEffect(lifecycle, events, resources) {
        withContext(CoroutineName("assignment-snackbar")) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                events.collect { event ->
                    val message = when (event) {
                        AssignmentEvent.RefreshUnavailable -> R.string.remote_load_error
                        AssignmentEvent.ChangesNotSynchronized -> R.string.remote_write_error
                        AssignmentEvent.RetryUnavailable -> R.string.remote_retry_error
                    }
                    Log.i("PlannerNotice", "show notice=$event")
                    host.showSnackbar(resources.getString(message))
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        PlannerNavigation(state = { screen.value }, onAction = onAction)
        SnackbarHost(
            hostState = host,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 72.dp),
        ) { Snackbar(it, Modifier.testTag("sync-snackbar")) }
    }
}
