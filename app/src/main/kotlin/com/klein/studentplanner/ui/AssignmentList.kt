package com.klein.studentplanner.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.klein.studentplanner.R
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.presentation.AssignmentListState
import com.klein.studentplanner.presentation.AssignmentOperation
import kotlinx.coroutines.launch
import java.time.ZoneId
import kotlin.math.roundToInt

@Composable
internal fun AssignmentListScreen(
    state: AssignmentListState,
    onCreate: () -> Unit,
    onOpen: (AssignmentId) -> Unit,
    onDelete: (AssignmentId) -> Unit,
    onSetDone: (AssignmentId, Boolean) -> Unit,
    onRetry: () -> Unit,
    onRetryNetwork: () -> Unit,
) {
    val assignments = state.assignments
    var pendingDeletion by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = assignments.firstOrNull { it.uid.toString() == pendingDeletion }
    val addLabel = stringResource(R.string.list_add)
    val zone = ZoneId.systemDefault()
    Box(
        Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Scaffold(
            modifier = Modifier.widthIn(max = 740.dp).fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = { ListHeading(assignments.size.takeIf { state.hasLoaded }, state.activeRefresh != null) },
            floatingActionButton = {
                if (state.canChange) {
                    FloatingActionButton(
                        onClick = onCreate,
                        modifier = Modifier.testTag("new-assignment").semantics { contentDescription = addLabel },
                    ) { Text("+", style = MaterialTheme.typography.headlineSmall) }
                }
            },
        ) { insets ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(insets).testTag("assignment-list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.hasLoaded && state.issue?.operation != AssignmentOperation.Load) item {
                    TextButton(
                        onClick = onRetryNetwork,
                        enabled = state.canChange && state.activeRefresh == null,
                        modifier = Modifier.testTag("retry-network"),
                    ) { Text(stringResource(R.string.action_sync)) }
                }
                val issue = state.issue
                if (issue?.operation == AssignmentOperation.Load) item {
                    Column(Modifier.testTag("load-error")) {
                        Text(stringResource(R.string.storage_error), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = onRetry, modifier = Modifier.testTag("retry-load")) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
                if (issue != null && issue.operation != AssignmentOperation.Load && issue.editor == null) item {
                    Text(stringResource(R.string.list_write_error), color = MaterialTheme.colorScheme.error)
                }
                if (state.activeLoad != null || !state.hasLoaded && issue == null || state.pendingWrite != null) item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Text(stringResource(if (state.pendingWrite != null) R.string.saving else R.string.loading))
                    }
                }
                if (state.hasLoaded && assignments.isEmpty()) item {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 24.dp).testTag("list-empty"),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(stringResource(R.string.list_empty), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.list_empty_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(assignments, key = { it.uid.toString() }) { assignment ->
                    AssignmentSwipeRow(
                        assignment = assignment,
                        zone = zone,
                        enabled = state.canChange,
                        onOpen = { onOpen(assignment.uid) },
                        onDelete = { pendingDeletion = assignment.uid.toString() },
                        onSetDone = { onSetDone(assignment.uid, !assignment.isDone) },
                    )
                }
            }
        }
    }

    if (selected != null) {
        AlertDialog(
            onDismissRequest = { pendingDeletion = null },
            title = { Text(stringResource(R.string.list_delete_title)) },
            text = { Text(selected.subject) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeletion = null
                        onDelete(selected.uid)
                    },
                    modifier = Modifier.testTag("delete-confirm"),
                ) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeletion = null }, modifier = Modifier.testTag("delete-cancel")) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun ListHeading(count: Int?, refreshing: Boolean) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(stringResource(R.string.app_name), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Text(
            stringResource(R.string.list_title), Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineMedium,
        )
        if (count != null) {
            Text(
                pluralStringResource(R.plurals.list_count, count, count), Modifier.testTag("assignment-count"),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (refreshing) {
            Text(
                stringResource(R.string.remote_loading), Modifier.testTag("remote-loading"),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private enum class DeleteReveal { Closed, Open }

@Composable
private fun AssignmentSwipeRow(
    assignment: Assignment,
    zone: ZoneId,
    enabled: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onSetDone: () -> Unit,
) {
    val actionWidth = 94.dp
    val actionPixels = with(LocalDensity.current) { actionWidth.toPx() }
    val anchors = remember(actionPixels) {
        DraggableAnchors {
            DeleteReveal.Closed at 0f
            DeleteReveal.Open at -actionPixels
        }
    }
    val dragState = rememberSaveable(saver = AnchoredDraggableState.Saver()) {
        AnchoredDraggableState(DeleteReveal.Closed)
    }
    SideEffect { dragState.updateAnchors(anchors) }
    val scope = rememberCoroutineScope()
    val closed = dragState.settledValue == DeleteReveal.Closed
    val revealAction = stringResource(R.string.list_reveal_delete)
    val shape = RoundedCornerShape(18.dp)

    Box(
        Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.errorContainer)
            .testTag("assignment-" + assignment.uid)
            .anchoredDraggable(
                state = dragState,
                orientation = Orientation.Horizontal,
                enabled = enabled,
                reverseDirection = false,
                flingBehavior = AnchoredDraggableDefaults.flingBehavior(dragState),
            ),
    ) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
            if (!closed) {
                TextButton(
                    onClick = onDelete,
                    enabled = enabled,
                    modifier = Modifier.width(actionWidth).testTag("delete-" + assignment.uid),
                ) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.onErrorContainer) }
            }
        }
        AssignmentCard(
            assignment, zone, enabled, onOpen, onSetDone,
            Modifier.absoluteOffset { IntOffset((dragState.offset.takeUnless(Float::isNaN) ?: 0f).roundToInt(), 0) }
                .semantics {
                    if (closed && enabled) {
                        customActions = listOf(CustomAccessibilityAction(revealAction) {
                            scope.launch { dragState.animateTo(DeleteReveal.Open) }
                            true
                        })
                    }
                },
        )
    }
}

@Composable
private fun AssignmentCard(
    assignment: Assignment,
    zone: ZoneId,
    enabled: Boolean,
    onOpen: () -> Unit,
    onSetDone: () -> Unit,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onOpen, enabled = enabled, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = if (assignment.isDone) scheme.surfaceDim else scheme.surface,
        contentColor = if (assignment.isDone) scheme.onSurfaceVariant else scheme.onSurface,
        border = BorderStroke(1.dp, scheme.outlineVariant),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.size(14.dp),
                    shape = RoundedCornerShape(4.dp),
                    color = Color(assignment.color.toArgb()),
                    border = BorderStroke(1.dp, scheme.outline),
                    content = {},
                )
                Text(assignment.subject, style = MaterialTheme.typography.titleMedium)
            }
            Text(assignment.text, style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val deadline = assignment.deadline
                Text(
                    if (deadline == null) stringResource(R.string.editor_no_deadline)
                    else stringResource(R.string.list_deadline, formatAssignmentDate(deadline, zone)),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    stringResource(R.string.list_importance, stringResource(assignment.importance.labelResource())),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    stringResource(if (assignment.isDone) R.string.list_status_done else R.string.list_status_active),
                    modifier = Modifier.testTag("done-" + assignment.uid)
                        .clickable(enabled = enabled, role = Role.Button, onClick = onSetDone),
                    color = scheme.primary,
                    textDecoration = TextDecoration.Underline,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}
