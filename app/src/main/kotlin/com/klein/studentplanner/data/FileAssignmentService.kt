package com.klein.studentplanner.data

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.presentation.AssignmentAction
import com.klein.studentplanner.presentation.AssignmentService
import com.klein.studentplanner.storage.FileStorage
import org.slf4j.LoggerFactory
import java.io.File
import java.io.IOException
import java.util.concurrent.Executor

/** All access to this FileStorage and file takes place on the graph's serial worker. */
internal class FileAssignmentService(
    private val storage: FileStorage,
    private val file: File,
    private val worker: Executor,
    private val samples: () -> List<Assignment>,
) : AssignmentService {
    override fun load(id: Long, respond: (AssignmentAction.LoadResult) -> Unit) {
        worker.execute {
            val result = ioOrFailure(AssignmentAction.LoadFailed(id)) {
                val snapshot = if (storage.load(file).fileFound) storage.assignments
                else storage.saveSnapshot(file, samples())
                AssignmentAction.Loaded(id, snapshot)
            }
            respond(result)
        }
    }

    override fun write(id: Long, assignments: List<Assignment>, respond: (AssignmentAction.WriteResult) -> Unit) {
        worker.execute {
            val result = ioOrFailure(AssignmentAction.WriteFailed(id)) {
                AssignmentAction.Written(id, storage.saveSnapshot(file, assignments))
            }
            respond(result)
        }
    }

    private fun <T> ioOrFailure(failure: T, io: () -> T): T = try {
        io()
    } catch (error: IOException) {
        logger.warn("Assignment file operation failed", error)
        failure
    } catch (error: SecurityException) {
        logger.warn("Assignment file access denied", error)
        failure
    }

    private companion object {
        val logger = LoggerFactory.getLogger(FileAssignmentService::class.java)
    }
}
