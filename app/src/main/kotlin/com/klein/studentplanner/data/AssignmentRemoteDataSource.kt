package com.klein.studentplanner.data

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory

internal interface AssignmentRemoteDataSource {
    suspend fun loadAll(): List<Assignment>
    suspend fun upsert(assignment: Assignment)
    suspend fun delete(id: AssignmentId)
}

internal enum class RemoteOperation { Load, Upsert, Delete }
internal data class RemoteCall(val operation: RemoteOperation, val id: AssignmentId?, val attempt: Int)

internal class FakeAssignmentRemoteDataSource(
    private val latencyMillis: Long,
    private val shouldFail: (RemoteCall) -> Boolean,
    initial: List<Assignment> = emptyList(),
) : AssignmentRemoteDataSource {
    private val mutex = Mutex()
    private val attempts = mutableMapOf<RemoteOperation, Int>()
    private val entries = initial.associateByTo(linkedMapOf(), Assignment::uid)

    override suspend fun loadAll(): List<Assignment> = request(RemoteOperation.Load) { entries.values.toList() }

    override suspend fun upsert(assignment: Assignment) {
        request(RemoteOperation.Upsert, assignment.uid) { entries[assignment.uid] = assignment }
    }

    override suspend fun delete(id: AssignmentId) {
        request(RemoteOperation.Delete, id) { entries.remove(id) }
    }

    private suspend fun <T> request(operation: RemoteOperation, id: AssignmentId? = null, result: () -> T): T {
        val call = mutex.withLock {
            val attempt = (attempts[operation] ?: 0) + 1
            attempts[operation] = attempt
            RemoteCall(operation, id, attempt)
        }
        logger.info("start operation={} id={} attempt={}", operation, id, call.attempt)
        delay(latencyMillis)
        currentCoroutineContext().ensureActive()
        if (shouldFail(call)) {
            logger.warn("offline operation={} id={} attempt={}", operation, id, call.attempt)
            throw IOException("Simulated network failure")
        }
        return mutex.withLock {
            currentCoroutineContext().ensureActive()
            result()
        }.also {
            logger.info("finish operation={} id={} attempt={}", operation, id, call.attempt)
        }
    }

    private companion object {
        val logger = LoggerFactory.getLogger("AssignmentRemote")
    }
}
