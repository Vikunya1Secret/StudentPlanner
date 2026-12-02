package com.klein.studentplanner.presentation

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.model.Importance
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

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

    fun toAssignmentOrNull(newId: () -> AssignmentId): Assignment? {
        if (subject.isBlank() || description.isBlank()) return null
        return Assignment(id ?: newId(), description, subject, importance, color, deadline, isDone)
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

    }
}

internal fun deadlineAtEndOf(date: LocalDate, zone: ZoneId): Instant =
    date.plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1)
