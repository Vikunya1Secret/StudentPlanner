package com.klein.studentplanner.model

import java.time.Instant

private val earliestDeadline = Instant.ofEpochMilli(Long.MIN_VALUE)
private val latestDeadline = Instant.ofEpochMilli(Long.MAX_VALUE)

data class Assignment(
    val uid: AssignmentId = AssignmentId.generate(),
    val text: String,
    val subject: String,
    val importance: Importance,
    val color: AssignmentColor = AssignmentColor.WHITE,
    val deadline: Instant? = null,
    val isDone: Boolean = false,
) {
    init {
        require(text.isNotBlank()) { "Assignment text must not be blank" }
        require(subject.isNotBlank()) { "Assignment subject must not be blank" }
        if (deadline != null) {
            require(deadline >= earliestDeadline && deadline <= latestDeadline && deadline.nano % 1_000_000 == 0) {
                "Deadline must be representable as epoch milliseconds without rounding"
            }
        }
    }

    companion object
}
