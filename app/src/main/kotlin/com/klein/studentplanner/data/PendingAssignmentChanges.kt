package com.klein.studentplanner.data

import com.klein.studentplanner.model.AssignmentId
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

internal enum class PendingChange { Save, Delete }

/** A null snapshot means this installation has yet to initialize sync tracking. */
internal interface PendingAssignmentChanges {
    suspend fun read(): Map<AssignmentId, PendingChange>?
    suspend fun write(changes: Map<AssignmentId, PendingChange>)
}

/** One latest intent per affected UUID. Assignment fields stay in the local cache. */
internal class FilePendingAssignmentChanges(
    private val file: File,
    private val io: CoroutineDispatcher,
) : PendingAssignmentChanges {
    override suspend fun read(): Map<AssignmentId, PendingChange>? = withContext(io) {
        if (Files.notExists(file.toPath())) return@withContext null
        file.readLines().associate { line ->
            val id = AssignmentId.parse(line.substringBefore(' ')) ?: throw IOException("Invalid pending UUID")
            val change = when (line.substringAfter(' ', "")) {
                PendingChange.Save.name -> PendingChange.Save
                PendingChange.Delete.name -> PendingChange.Delete
                else -> throw IOException("Invalid pending operation")
            }
            id to change
        }
    }

    override suspend fun write(changes: Map<AssignmentId, PendingChange>) {
        withContext(io) {
            val temporary = Files.createTempFile(file.toPath().toAbsolutePath().parent, "pending-", ".tmp")
            try {
                temporary.toFile().writeText(changes.entries.joinToString("\n") { (id, change) -> "$id ${change.name}" })
                Files.move(temporary, file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temporary)
            }
        }
    }
}
