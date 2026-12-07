package com.klein.studentplanner.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.withResumed
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.klein.studentplanner.R
import com.klein.studentplanner.presentation.AssignmentAction
import com.klein.studentplanner.presentation.AssignmentListState
import com.klein.studentplanner.presentation.PickerColor
import kotlinx.serialization.Serializable

@Serializable
internal data object AssignmentListRoute

@Serializable
internal data class AssignmentEditorRoute(val assignmentId: String? = null)

@Serializable
internal data object ColorPickerRoute

private const val COLOR_INPUT = "color_input"
private const val COLOR_RESULT = "color_result"
internal const val PICKER_ENTER_MILLIS = 360
internal const val PICKER_EXIT_MILLIS = 300

@Composable
internal fun PlannerNavigation(state: () -> AssignmentListState, onAction: (AssignmentAction.UserAction) -> Unit) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = AssignmentListRoute,
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
    ) {
        composable<AssignmentListRoute> { entry ->
            AssignmentListScreen(
                state = state(),
                onCreate = {
                    if (navController.canAct(entry) && state().canChange) {
                        navController.navigate(AssignmentEditorRoute()) { launchSingleTop = true }
                    }
                },
                onOpen = { id ->
                    if (navController.canAct(entry) && state().canChange) {
                        navController.navigate(AssignmentEditorRoute(id.toString())) { launchSingleTop = true }
                    }
                },
                onDelete = { id -> if (navController.canAct(entry)) onAction(AssignmentAction.Delete(id)) },
                onSetDone = { id, done ->
                    if (navController.canAct(entry)) onAction(AssignmentAction.SetDone(id, done))
                },
                onRetry = { if (navController.canAct(entry)) onAction(AssignmentAction.Load) },
                onRetryNetwork = { if (navController.canAct(entry)) onAction(AssignmentAction.RetryNetwork) },
            )
        }
        composable<AssignmentEditorRoute>(
            exitTransition = {
                if (targetState.destination.hasRoute<ColorPickerRoute>()) {
                    fadeOut(tween(PICKER_ENTER_MILLIS), targetAlpha = .65f)
                } else ExitTransition.None
            },
            popEnterTransition = {
                if (initialState.destination.hasRoute<ColorPickerRoute>()) {
                    fadeIn(tween(PICKER_EXIT_MILLIS), initialAlpha = .65f)
                } else EnterTransition.None
            },
        ) { entry ->
            val snapshot = state()
            val close: () -> Unit = { if (navController.canAct(entry)) navController.popBackStack() }
            if (!snapshot.hasLoaded) {
                EditorLoading(snapshot.issue != null, close) { onAction(AssignmentAction.Load) }
            } else {
                val initialDraft = remember(entry) {
                    snapshot.draftFor(entry.toRoute<AssignmentEditorRoute>().assignmentId)
                }
                if (initialDraft == null) {
                    UnavailableEditor(close)
                    return@composable
                }
                var draft by rememberSaveable(stateSaver = assignmentDraftSaver(initialDraft)) {
                    mutableStateOf(initialDraft)
                }
                val currentEntry by navController.currentBackStackEntryAsState()
                val receipt = snapshot.saveReceipt?.takeIf { it.editor == entry.id }
                val saving = snapshot.pendingWrite?.editor == entry.id || receipt != null
                LaunchedEffect(receipt) {
                    if (receipt != null) entry.lifecycle.withResumed {
                        if (navController.canAct(entry)) {
                            navController.popBackStack()
                            onAction(AssignmentAction.ConsumeSave(receipt))
                        }
                    }
                }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME, lifecycleOwner = entry) {
                    entry.savedStateHandle.remove<FloatArray>(COLOR_RESULT)?.toPickerColor()?.let { result ->
                        draft = draft.copy(customColor = result, usesCustomColor = true)
                    }
                }
                AssignmentEditor(
                    draft = draft,
                    isDirty = draft != initialDraft,
                    isActive = currentEntry == entry,
                    saving = saving,
                    saveFailure = snapshot.issue?.takeIf { it.editor == entry.id }?.failure,
                    onDraftChange = { if (!saving) draft = it },
                    onOpenPicker = {
                        if (navController.canAct(entry) && !saving) {
                            val initialColor = draft.customColor ?: PickerColor.fromRgb(draft.standardColor.rgb)
                            entry.savedStateHandle[COLOR_INPUT] = initialColor.toFloats()
                            navController.navigate(ColorPickerRoute) { launchSingleTop = true }
                        }
                    },
                    onSave = {
                        if (navController.canAct(entry)) {
                            onAction(AssignmentAction.SaveDraft(entry.id, draft))
                        }
                    },
                    onClose = close,
                )
            }
        }
        composable<ColorPickerRoute>(
            enterTransition = {
                slideInVertically(tween(PICKER_ENTER_MILLIS)) { it } + fadeIn(tween(PICKER_ENTER_MILLIS))
            },
            popExitTransition = {
                slideOutVertically(tween(PICKER_EXIT_MILLIS)) { it } + fadeOut(tween(PICKER_EXIT_MILLIS))
            },
        ) { entry ->
            val editor = remember(entry) { navController.getBackStackEntry<AssignmentEditorRoute>() }
            var color by rememberSaveable(stateSaver = pickerColorSaver) {
                val input = editor.savedStateHandle.get<FloatArray>(COLOR_INPUT)
                mutableStateOf(input?.toPickerColor() ?: PickerColor.fromRgb(0xFFFFFF))
            }
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding()) {
                    ColorPicker(
                        color = color,
                        onColorChange = { color = it },
                        onConfirm = {
                            if (navController.canAct(entry)) {
                                editor.savedStateHandle[COLOR_RESULT] = color.toFloats()
                                navController.popBackStack()
                            }
                        },
                        onCancel = { if (navController.canAct(entry)) navController.popBackStack() },
                    )
                }
            }
        }
    }
}

private fun NavController.canAct(entry: NavBackStackEntry): Boolean =
    currentBackStackEntry == entry && entry.lifecycle.currentState == Lifecycle.State.RESUMED

private fun PickerColor.toFloats(): FloatArray = floatArrayOf(hue, saturation, brightness)
private fun FloatArray.toPickerColor(): PickerColor = PickerColor(this[0], this[1], this[2])

@Composable
private fun EditorLoading(failed: Boolean, onBack: () -> Unit, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PlannerBackButton(onBack)
        if (failed) {
            Text(stringResource(R.string.storage_error), color = MaterialTheme.colorScheme.error)
            TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
        } else {
            CircularProgressIndicator()
        }
    }
}

@Composable
private fun UnavailableEditor(onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding().imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PlannerBackButton(onBack)
        Text(stringResource(R.string.editor_unavailable), style = MaterialTheme.typography.titleLarge)
    }
}
