package com.klein.studentplanner.ui

import androidx.compose.runtime.saveable.listSaver
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.presentation.AssignmentDraft
import com.klein.studentplanner.presentation.PickerColor
import com.klein.studentplanner.presentation.deadlineAtEndOf
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

internal fun assignmentDraftSaver(initial: AssignmentDraft) = listSaver<AssignmentDraft, Any?>(
    save = {
        listOf(
            it.subject.takeUnless { subject -> subject == initial.subject },
            it.description.takeUnless { description -> description == initial.description },
            it.deadline != null, it.deadline?.toEpochMilli() ?: 0L,
            it.isDone, it.importance.name, it.standardColor.rgb,
            it.customColor != null, it.customColor?.hue ?: 0f,
            it.customColor?.saturation ?: 0f, it.customColor?.brightness ?: 0f, it.usesCustomColor,
        )
    },
    restore = {
        AssignmentDraft(
            id = initial.id,
            subject = it[0] as String? ?: initial.subject,
            description = it[1] as String? ?: initial.description,
            deadline = if (it[2] as Boolean) Instant.ofEpochMilli(it[3] as Long) else null,
            isDone = it[4] as Boolean,
            importance = Importance.valueOf(it[5] as String),
            standardColor = AssignmentColor(it[6] as Int),
            customColor = if (it[7] as Boolean) PickerColor(it[8] as Float, it[9] as Float, it[10] as Float) else null,
            usesCustomColor = it[11] as Boolean,
        )
    },
)

internal val pickerColorSaver = listSaver<PickerColor, Float>(
    save = { listOf(it.hue, it.saturation, it.brightness) },
    restore = { PickerColor(it[0], it[1], it[2]) },
)

// Material 3 DatePicker represents a calendar day as midnight UTC, regardless of the device zone.
internal fun datePickerMillis(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

internal fun datePickerDeadline(utcMillis: Long, zone: ZoneId): Instant =
    deadlineAtEndOf(Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate(), zone)
