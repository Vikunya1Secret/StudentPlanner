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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.klein.studentplanner.R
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
internal fun PlannerNavigation(session: AssignmentSession) {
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
                assignments = session.assignments,
                storageUnavailable = session.storageUnavailable,
                onCreate = {
                    if (navController.canAct(entry)) {
                        navController.navigate(AssignmentEditorRoute()) { launchSingleTop = true }
                    }
                },
                onOpen = { id ->
                    if (navController.canAct(entry)) {
                        navController.navigate(AssignmentEditorRoute(id.toString())) { launchSingleTop = true }
                    }
                },
                onDelete = { id -> if (navController.canAct(entry)) session.delete(id) },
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
            val initialDraft = remember(entry) {
                session.draftFor(entry.toRoute<AssignmentEditorRoute>().assignmentId)
            }
            if (initialDraft == null) {
                UnavailableEditor { if (navController.canAct(entry)) navController.popBackStack() }
            } else {
                var draft by rememberSaveable(stateSaver = AssignmentDraft.saver(initialDraft)) {
                    mutableStateOf(initialDraft)
                }
                val currentEntry by navController.currentBackStackEntryAsState()
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME, lifecycleOwner = entry) {
                    entry.savedStateHandle.remove<FloatArray>(COLOR_RESULT)?.toPickerColor()?.let { result ->
                        draft = draft.copy(customColor = result, usesCustomColor = true)
                    }
                }
                AssignmentEditor(
                    draft = draft,
                    isDirty = draft != initialDraft,
                    isActive = currentEntry == entry,
                    onDraftChange = { draft = it },
                    onOpenPicker = {
                        if (navController.canAct(entry)) {
                            val initialColor = draft.customColor ?: PickerColor.fromRgb(draft.standardColor.rgb)
                            entry.savedStateHandle[COLOR_INPUT] = initialColor.toFloats()
                            navController.navigate(ColorPickerRoute) { launchSingleTop = true }
                        }
                    },
                    onSave = {
                        if (navController.canAct(entry) && session.save(draft)) {
                            navController.popBackStack()
                        }
                    },
                    onClose = { if (navController.canAct(entry)) navController.popBackStack() },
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
            var color by rememberSaveable(stateSaver = PickerColor.Saver) {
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
private fun UnavailableEditor(onBack: () -> Unit) {
    Column(
        Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding().imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PlannerBackButton(onBack)
        Text(stringResource(R.string.editor_unavailable), style = MaterialTheme.typography.titleLarge)
    }
}
