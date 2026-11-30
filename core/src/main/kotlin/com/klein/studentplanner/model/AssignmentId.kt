package com.klein.studentplanner.model

import java.util.UUID

@JvmInline
value class AssignmentId(val value: UUID) {
    override fun toString(): String = value.toString()

    companion object {
        private val canonicalUuid = Regex("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

        fun generate(): AssignmentId = AssignmentId(UUID.randomUUID())

        fun parse(raw: String): AssignmentId? =
            if (canonicalUuid.matches(raw)) AssignmentId(UUID.fromString(raw)) else null
    }
}
