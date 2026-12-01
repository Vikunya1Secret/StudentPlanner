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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.klein.studentplanner.R
import com.klein.studentplanner.model.Importance
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun AssignmentEditor(initialDraft: AssignmentDraft, storageUnavailable: Boolean = false) {
    var draft by rememberSaveable(stateSaver = AssignmentDraft.Saver) { mutableStateOf(initialDraft) }
    var pickerOpen by rememberSaveable { mutableStateOf(false) }
    var pickerColor by rememberSaveable(stateSaver = PickerColor.Saver) {
        mutableStateOf(PickerColor.fromRgb(0x164B42))
    }
    val editorScroll = rememberScrollState()
    val zone = ZoneId.systemDefault()

    fun openPicker() {
        pickerColor = draft.customColor ?: PickerColor.fromRgb(draft.standardColor.rgb)
        pickerOpen = true
    }

    BackHandler(enabled = pickerOpen) { pickerOpen = false }
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize(),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().systemBarsPadding().displayCutoutPadding().imePadding(),
        ) {
            if (pickerOpen) {
                ColorPicker(
                    color = pickerColor,
                    onColorChange = { pickerColor = it },
                    onConfirm = {
                        draft = draft.copy(customColor = pickerColor, usesCustomColor = true)
                        pickerOpen = false
                    },
                    onCancel = { pickerOpen = false },
                )
            } else {
                val descriptionMaxLines = ((maxHeight.value - 64f) / 28f).toInt().coerceIn(2, 7)
                AssignmentEditScreen(
                    draft = draft,
                    onDraftChange = { draft = it },
                    zone = zone,
                    onOpenPicker = ::openPicker,
                    storageUnavailable = storageUnavailable,
                    descriptionMaxLines = descriptionMaxLines,
                    modifier = Modifier.fillMaxSize().testTag("editor").verticalScroll(editorScroll),
                )
            }
        }
    }
}

@Composable
internal fun AssignmentEditScreen(
    draft: AssignmentDraft,
    onDraftChange: (AssignmentDraft) -> Unit,
    zone: ZoneId,
    onOpenPicker: () -> Unit,
    storageUnavailable: Boolean,
    descriptionMaxLines: Int,
    modifier: Modifier = Modifier,
) {
    var calendarOpen by rememberSaveable { mutableStateOf(false) }
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EditorHeading(storageUnavailable)
            AssignmentFields(
                subject = draft.subject,
                description = draft.description,
                isDone = draft.isDone,
                maxLines = descriptionMaxLines,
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
private fun EditorHeading(storageUnavailable: Boolean) {
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(stringResource(R.string.app_name), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Text(
            stringResource(R.string.editor_title), Modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            stringResource(if (storageUnavailable) R.string.storage_error else R.string.editor_draft),
            color = if (storageUnavailable) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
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
    onSubjectChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isDone) scheme.surfaceDim else scheme.surface,
        modifier = Modifier.testTag(if (isDone) "details-completed" else "details-active"),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = subject, onValueChange = onSubjectChange,
                label = { Text(stringResource(R.string.editor_subject)) },
                singleLine = true, modifier = Modifier.fillMaxWidth().testTag("subject"),
            )
            OutlinedTextField(
                value = description, onValueChange = onDescriptionChange,
                label = { Text(stringResource(R.string.editor_description)) },
                minLines = minOf(3, maxLines), maxLines = maxLines,
                modifier = Modifier.fillMaxWidth().testTag("description"),
            )
        }
    }
}

@Composable
private fun DeadlineField(deadline: Instant?, zone: ZoneId, onEdit: () -> Unit, onClear: () -> Unit) {
    val date = deadline?.atZone(zone)?.toLocalDate()
    val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(Locale.forLanguageTag("ru"))
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(R.string.editor_deadline), style = MaterialTheme.typography.titleMedium)
        Text(date?.format(formatter) ?: stringResource(R.string.editor_no_deadline), Modifier.testTag("deadline-value"))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onEdit, modifier = Modifier.testTag("deadline-edit")) {
                Text(stringResource(if (date == null) R.string.editor_choose_date else R.string.editor_change_date))
            }
            if (date != null) TextButton(onClick = onClear, modifier = Modifier.testTag("deadline-clear")) {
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
                val label = when (value) {
                    Importance.LOW -> R.string.importance_low
                    Importance.NORMAL -> R.string.importance_normal
                    Importance.HIGH -> R.string.importance_high
                }
                SegmentedButton(
                    selected = importance == value, onClick = { onChange(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, Importance.entries.size),
                    modifier = Modifier.testTag("importance-${value.name}"),
                ) { Text(stringResource(label)) }
            }
        }
    }
}

@Preview(name = "Компактный экран", widthDp = 320, heightDp = 640)
@Composable
private fun EmptyEditorPreview() = PlannerTheme { AssignmentEditor(AssignmentDraft()) }

@Preview(name = "Выполнено, тёмная тема", widthDp = 411, heightDp = 850)
@Composable
private fun CompletedEditorPreview() = PlannerTheme(dark = true) {
    AssignmentEditor(AssignmentDraft(subject = "Математика", description = "Проверить решение задачи.", isDone = true))
}

@Preview(name = "Альбомная ориентация", widthDp = 850, heightDp = 411)
@Preview(name = "Планшет", widthDp = 820, heightDp = 1024)
@Composable
private fun LongEditorPreview() = PlannerTheme {
    AssignmentEditor(AssignmentDraft(subject = "Проектный практикум", description = "Сверить результаты, приложить графики и подготовить выводы. ".repeat(12)))
}
