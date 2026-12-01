package com.klein.studentplanner.ui

import androidx.compose.runtime.saveable.listSaver
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.model.Importance
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

internal val standardColors = listOf(0xFFFFFF, 0xBCE8D1, 0xB9DDF7, 0xF7DB85, 0xF4BCC9).map(::AssignmentColor)

internal data class AssignmentDraft(
    val id: AssignmentId? = null,
    val subject: String = "",
    val description: String = "",
    val deadline: Instant? = null,
    val isDone: Boolean = false,
    val importance: Importance = Importance.NORMAL,
    val standardColor: AssignmentColor = AssignmentColor.WHITE,
    val customColor: PickerColor? = null,
    val usesCustomColor: Boolean = false,
) {
    val color: AssignmentColor
        get() = if (usesCustomColor && customColor != null) AssignmentColor(customColor.toRgb()) else standardColor

    fun toAssignmentOrNull(): Assignment? {
        if (subject.isBlank() || description.isBlank()) return null
        return Assignment(id ?: AssignmentId.generate(), description, subject, importance, color, deadline, isDone)
    }

    companion object {
        fun from(assignment: Assignment?): AssignmentDraft {
            if (assignment == null) return AssignmentDraft()
            val isStandard = assignment.color in standardColors
            return AssignmentDraft(
                id = assignment.uid,
                subject = assignment.subject,
                description = assignment.text,
                deadline = assignment.deadline,
                isDone = assignment.isDone,
                importance = assignment.importance,
                standardColor = if (isStandard) assignment.color else AssignmentColor.WHITE,
                customColor = if (isStandard) null else PickerColor.fromRgb(assignment.color.rgb),
                usesCustomColor = !isStandard,
            )
        }

        val Saver = listSaver<AssignmentDraft, Any>(
            save = {
                listOf(
                    it.id?.toString().orEmpty(), it.subject, it.description,
                    it.deadline != null, it.deadline?.toEpochMilli() ?: 0L,
                    it.isDone, it.importance.name, it.standardColor.rgb,
                    it.customColor != null, it.customColor?.hue ?: 0f,
                    it.customColor?.saturation ?: 0f, it.customColor?.brightness ?: 0f, it.usesCustomColor,
                )
            },
            restore = {
                AssignmentDraft(
                    id = AssignmentId.parse(it[0] as String),
                    subject = it[1] as String,
                    description = it[2] as String,
                    deadline = if (it[3] as Boolean) Instant.ofEpochMilli(it[4] as Long) else null,
                    isDone = it[5] as Boolean,
                    importance = Importance.valueOf(it[6] as String),
                    standardColor = AssignmentColor(it[7] as Int),
                    customColor = if (it[8] as Boolean) PickerColor(it[9] as Float, it[10] as Float, it[11] as Float) else null,
                    usesCustomColor = it[12] as Boolean,
                )
            },
        )
    }
}

// Material 3 DatePicker represents a calendar day as midnight UTC, regardless of the device zone.
internal fun datePickerMillis(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

internal fun datePickerDeadline(utcMillis: Long, zone: ZoneId): Instant =
    Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
        .plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1)
