package com.klein.studentplanner.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.klein.studentplanner.R
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.presentation.AssignmentDraft
import com.klein.studentplanner.presentation.AssignmentFailure
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun AssignmentEditor(
    draft: AssignmentDraft,
    isDirty: Boolean,
    isActive: Boolean,
    onDraftChange: (AssignmentDraft) -> Unit,
    onOpenPicker: () -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    saving: Boolean = false,
    saveFailure: AssignmentFailure? = null,
) {
    val editorScroll = rememberScrollState()
    val zone = ZoneId.systemDefault()
    var discardOpen by rememberSaveable { mutableStateOf(false) }
    var showErrors by rememberSaveable { mutableStateOf(false) }

    fun requestClose() {
        if (!saving) {
            if (isDirty) discardOpen = true else onClose()
        }
    }

    BackHandler(enabled = isActive) { requestClose() }
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding().imePadding(),
        ) {
            val descriptionMaxLines = ((maxHeight.value - 64f) / 28f).toInt().coerceIn(2, 7)
            AssignmentEditScreen(
                draft = draft,
                onDraftChange = onDraftChange,
                zone = zone,
                onOpenPicker = onOpenPicker,
                onBack = ::requestClose,
                onSave = {
                    showErrors = true
                    if (draft.subject.isNotBlank() && draft.description.isNotBlank()) onSave()
                },
                showErrors = showErrors,
                saving = saving,
                saveFailure = saveFailure,
                descriptionMaxLines = descriptionMaxLines,
                modifier = Modifier.fillMaxSize().testTag("editor").verticalScroll(editorScroll),
            )
        }
    }
    if (discardOpen && isActive) {
        AlertDialog(
            onDismissRequest = { discardOpen = false },
            title = { Text(stringResource(R.string.editor_discard_title)) },
            text = { Text(stringResource(R.string.editor_discard_message)) },
            confirmButton = {
                TextButton(onClick = onClose, modifier = Modifier.testTag("discard-confirm")) {
                    Text(stringResource(R.string.editor_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { discardOpen = false }, modifier = Modifier.testTag("discard-cancel")) {
                    Text(stringResource(R.string.editor_continue))
                }
            },
        )
    }
}

@Composable
internal fun AssignmentEditScreen(
    draft: AssignmentDraft,
    onDraftChange: (AssignmentDraft) -> Unit,
    zone: ZoneId,
    onOpenPicker: () -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
    showErrors: Boolean,
    saving: Boolean,
    saveFailure: AssignmentFailure?,
    descriptionMaxLines: Int,
    modifier: Modifier = Modifier,
) {
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EditorHeading(isCreating = draft.id == null, onBack, onSave, saving)
            if (saveFailure != null) {
                val expired = saveFailure == AssignmentFailure.ExpiredDeadline
                Text(
                    stringResource(if (expired) R.string.deadline_expired else R.string.save_error),
                    Modifier.testTag(if (expired) "deadline-error" else "save-error"),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
                )
            }
            AssignmentFields(
                subject = draft.subject,
                description = draft.description,
                isDone = draft.isDone,
                maxLines = descriptionMaxLines,
                showErrors = showErrors,
                onSubjectChange = { onDraftChange(draft.copy(subject = it)) },
                onDescriptionChange = { onDraftChange(draft.copy(description = it)) },
            )
            EditorSection {
                DeadlineField(
                    deadline = draft.deadline,
                    zone = zone,
                    onEdit = { calendarOpen = true },
                    onClear = { onDraftChange(draft.copy(deadline = null)) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                CompletionField(draft.isDone) { onDraftChange(draft.copy(isDone = it)) }
            }
            EditorSection {
                ColorChoices(
                    standardColor = draft.standardColor,
                    customColor = draft.customColor,
                    usesCustomColor = draft.usesCustomColor,
                    onStandardColor = { onDraftChange(draft.copy(standardColor = it, usesCustomColor = false)) },
                    onCustomColor = {
                        if (draft.customColor == null) onOpenPicker()
                        else onDraftChange(draft.copy(usesCustomColor = true))
                    },
                    onOpenPicker = onOpenPicker,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ImportanceField(draft.importance) { onDraftChange(draft.copy(importance = it)) }
            }
        }
    }
    if (calendarOpen) {
        DeadlineDialog(
            date = draft.deadline?.atZone(zone)?.toLocalDate() ?: LocalDate.now(zone),
            onDismiss = { calendarOpen = false },
            onDate = {
                onDraftChange(draft.copy(deadline = datePickerDeadline(it, zone)))
                calendarOpen = false
            },
        )
    }
}

@Composable
private fun EditorHeading(isCreating: Boolean, onBack: () -> Unit, onSave: () -> Unit, saving: Boolean) {
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PlannerBackButton(onBack)
            Text(
                stringResource(R.string.app_name), Modifier.weight(1f),
                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge,
            )
            Button(onClick = onSave, enabled = !saving, modifier = Modifier.testTag("assignment-save")) {
                Text(stringResource(if (saving) R.string.saving else R.string.action_save))
            }
        }
        Text(
            stringResource(if (isCreating) R.string.editor_create else R.string.editor_title), Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
        )
    }
}

@Composable
internal fun PlannerBackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack, modifier = Modifier.testTag("assignment-back")) {
        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.action_back))
    }
}

@Composable
private fun EditorSection(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
    }
}

@Composable
private fun AssignmentFields(
    subject: String,
    description: String,
    isDone: Boolean,
    maxLines: Int,
    showErrors: Boolean,
    onSubjectChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var subjectTooLong by rememberSaveable { mutableStateOf(false) }
    var descriptionTooLong by rememberSaveable { mutableStateOf(false) }
    val subjectRequired = showErrors && subject.isBlank()
    val descriptionRequired = showErrors && description.isBlank()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isDone) scheme.surfaceDim else scheme.surface,
        modifier = Modifier.testTag(if (isDone) "details-completed" else "details-active"),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = subject,
                onValueChange = {
                    subjectTooLong = it.length > 160
                    if (!subjectTooLong) onSubjectChange(it)
                },
                label = { Text(stringResource(R.string.editor_subject)) },
                isError = subjectRequired,
                supportingText = when {
                    subjectTooLong -> {{ Text(stringResource(R.string.editor_subject_limit)) }}
                    subjectRequired -> {{ Text(stringResource(R.string.editor_required), Modifier.testTag("subject-required")) }}
                    else -> null
                },
                singleLine = true, modifier = Modifier.fillMaxWidth().testTag("subject"),
            )
            OutlinedTextField(
                value = description,
                onValueChange = {
                    descriptionTooLong = it.length > 16_000
                    if (!descriptionTooLong) onDescriptionChange(it)
                },
                label = { Text(stringResource(R.string.editor_description)) },
                isError = descriptionRequired,
                supportingText = when {
                    descriptionTooLong -> {{ Text(stringResource(R.string.editor_description_limit)) }}
                    descriptionRequired -> {{ Text(stringResource(R.string.editor_required), Modifier.testTag("description-required")) }}
                    else -> null
                },
                minLines = minOf(3, maxLines), maxLines = maxLines,
                modifier = Modifier.fillMaxWidth().testTag("description"),
            )
        }
    }
}

@Composable
private fun DeadlineField(deadline: Instant?, zone: ZoneId, onEdit: () -> Unit, onClear: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(R.string.editor_deadline), style = MaterialTheme.typography.titleMedium)
        Text(deadline?.let { formatAssignmentDate(it, zone) } ?: stringResource(R.string.editor_no_deadline), Modifier.testTag("deadline-value"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onEdit, modifier = Modifier.testTag("deadline-edit")) {
                Text(stringResource(if (deadline == null) R.string.editor_choose_date else R.string.editor_change_date))
            }
            if (deadline != null) TextButton(onClick = onClear, modifier = Modifier.testTag("deadline-clear")) {
                Text(stringResource(R.string.editor_remove_date))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeadlineDialog(date: LocalDate, onDismiss: () -> Unit, onDate: (Long) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = datePickerMillis(date))
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let(onDate) }, enabled = state.selectedDateMillis != null,
                modifier = Modifier.testTag("deadline-confirm"),
            ) { Text(stringResource(R.string.action_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        DatePicker(
            state = state,
            showModeToggle = false,
            modifier = Modifier.verticalScroll(rememberScrollState()).testTag("calendar"),
        )
    }
}

@Composable
private fun CompletionField(done: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = done, role = Role.Checkbox, onValueChange = onChange).testTag("completion"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = done, onCheckedChange = null)
        Text(stringResource(R.string.editor_done))
    }
}

@Composable
private fun ImportanceField(importance: Importance, onChange: (Importance) -> Unit) {
    Column {
        Text(stringResource(R.string.editor_importance), style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Importance.entries.forEachIndexed { index, value ->
                SegmentedButton(
                    selected = importance == value, onClick = { onChange(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, Importance.entries.size),
                    modifier = Modifier.testTag("importance-${value.name}"),
                ) { Text(stringResource(value.labelResource())) }
            }
        }
    }
}

internal fun Importance.labelResource(): Int = when (this) {
    Importance.LOW -> R.string.importance_low
    Importance.NORMAL -> R.string.importance_normal
    Importance.HIGH -> R.string.importance_high
}

private val russianDateFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
    .withLocale(Locale.forLanguageTag("ru"))

internal fun formatAssignmentDate(deadline: Instant, zone: ZoneId): String =
    deadline.atZone(zone).toLocalDate().format(russianDateFormatter)

@Composable
private fun EditorPreview(draft: AssignmentDraft) {
    AssignmentEditor(draft, false, false, {}, {}, {}, {})
}

@Preview(name = "Компактный экран", widthDp = 320, heightDp = 640)
@Composable
private fun EmptyEditorPreview() = PlannerTheme { EditorPreview(AssignmentDraft()) }

@Preview(name = "Выполнено, тёмная тема", widthDp = 411, heightDp = 850)
@Composable
private fun CompletedEditorPreview() = PlannerTheme(dark = true) {
    EditorPreview(AssignmentDraft(subject = "Математика", description = "Проверить решение задачи.", isDone = true))
}

@Preview(name = "Альбомная ориентация", widthDp = 850, heightDp = 411)
@Preview(name = "Планшет", widthDp = 820, heightDp = 1024)
@Composable
private fun LongEditorPreview() = PlannerTheme {
    EditorPreview(AssignmentDraft(subject = "Проектный практикум", description = "Сверить результаты, приложить графики и подготовить выводы. ".repeat(12)))
}
