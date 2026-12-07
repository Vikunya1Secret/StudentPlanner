package com.klein.studentplanner.data

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import java.io.IOException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory

internal sealed interface AssignmentChange {
    val id: AssignmentId
    data class Save(val assignment: Assignment) : AssignmentChange {
        override val id: AssignmentId get() = assignment.uid
    }
    data class Delete(override val id: AssignmentId) : AssignmentChange
    data class SetDone(override val id: AssignmentId, val done: Boolean) : AssignmentChange
}

internal sealed interface WriteProgress {
    data class Persisted(val snapshot: AssignmentSnapshot) : WriteProgress
    data class Synchronized(val successful: Boolean) : WriteProgress
}

internal interface AssignmentRepository {
    fun observeAssignments(): Flow<AssignmentSnapshot>
    suspend fun load(): AssignmentSnapshot
    suspend fun getAssignment(id: AssignmentId): Assignment?
    fun write(change: AssignmentChange): Flow<WriteProgress>
    suspend fun refreshFromBackend(): Boolean
    suspend fun retryNetwork(): Boolean = refreshFromBackend()
}

internal class CachedAssignmentRepository(
    private val local: AssignmentLocalDataSource,
    private val remote: AssignmentRemoteDataSource,
    private val pending: PendingAssignmentChanges,
    private val applyRemoteSnapshot: Boolean = true,
) : AssignmentRepository {
    private val disk = Mutex()
    private val network = Mutex()
    private val generations = mutableMapOf<AssignmentId, Generation>()
    private var nextGeneration = 0L

    private data class Generation(val committed: Long, val attempted: Long = 0)
    private data class LocalWrite(val snapshot: AssignmentSnapshot, val outgoing: Outgoing)
    private data class Outgoing(val kind: PendingChange, val assignment: Assignment?, val generation: Long?)

    override fun observeAssignments(): Flow<AssignmentSnapshot> = local.observe()

    override suspend fun load(): AssignmentSnapshot = disk.withLock {
        local.loadAll().also { pendingOrInitialize(it) }
    }

    override suspend fun getAssignment(id: AssignmentId): Assignment? = local.getById(id)

    override fun write(change: AssignmentChange): Flow<WriteProgress> = flow {
        val write = persist(change)
        emit(WriteProgress.Persisted(write.snapshot))
        emit(WriteProgress.Synchronized(trySync {
            network.withLock { sendPending(change.id, write.outgoing) }
        }))
    }

    private suspend fun persist(change: AssignmentChange): LocalWrite = disk.withLock {
        currentCoroutineContext().ensureActive()
        val before = pendingOrInitialize(local.loadAll())
        val kind = if (change is AssignmentChange.Delete) PendingChange.Delete else PendingChange.Save
        // Complete the short local commit even when the caller leaves during the atomic write.
        withContext(NonCancellable) {
            pending.write(before + (change.id to kind))
            val snapshot = try {
                when (change) {
                    is AssignmentChange.Save -> local.save(change.assignment)
                    is AssignmentChange.Delete -> local.delete(change.id)
                    is AssignmentChange.SetDone -> local.setDone(change.id, change.done)
                }
            } catch (error: IOException) {
                restorePending(before, error)
                throw error
            } catch (error: SecurityException) {
                restorePending(before, error)
                throw error
            }
            val generation = ++nextGeneration
            generations[change.id] = Generation(generation, generations[change.id]?.attempted ?: 0)
            val assignment = snapshot.assignments.firstOrNull { it.uid == change.id }
            LocalWrite(snapshot, Outgoing(kind, assignment, generation))
        }
    }

    private suspend fun restorePending(before: Map<AssignmentId, PendingChange>, failure: Exception) {
        try {
            pending.write(before)
        } catch (restore: IOException) {
            failure.addSuppressed(restore)
        } catch (restore: SecurityException) {
            failure.addSuppressed(restore)
        }
    }

    private suspend fun sendPending(id: AssignmentId, immediate: Outgoing? = null) {
        val outgoing = disk.withLock {
            val current = generations[id]
            val prepared = immediate ?: run {
                val kind = pending.read()?.get(id) ?: return
                Outgoing(kind, local.getById(id), current?.committed)
            }
            val ordinal = prepared.generation
            if (ordinal != null) {
                if (current == null || ordinal < current.attempted) return
                generations[id] = current.copy(attempted = ordinal)
            }
            prepared
        }
        when (outgoing.kind) {
            PendingChange.Save -> outgoing.assignment?.let { remote.upsert(it) }
            PendingChange.Delete -> {
                // A restart between recording the intent and writing the cache can leave the row intact.
                if (outgoing.assignment != null) throw IOException("Local deletion not confirmed")
                remote.delete(id)
            }
        }
        disk.withLock {
            if (outgoing.generation == generations[id]?.committed) {
                val changes = pending.read().orEmpty()
                pending.write(changes - id)
                generations.remove(id)
            }
        }
    }

    override suspend fun refreshFromBackend(): Boolean = trySync {
        network.withLock { refresh() }
    }

    override suspend fun retryNetwork(): Boolean = network.withLock {
        val ids = try {
            disk.withLock { pending.read().orEmpty().keys.toList() }
        } catch (_: IOException) {
            return@withLock false
        } catch (_: SecurityException) {
            return@withLock false
        }
        var successful = true
        for (id in ids) if (!trySync { sendPending(id) }) successful = false
        trySync { refresh() } && successful
    }

    private suspend fun refresh() {
        val baseline = disk.withLock { local.loadAll() }
        val server = remote.loadAll()
        if (!applyRemoteSnapshot) return
        disk.withLock {
            val latest = local.loadAll()
            if (baseline.revision != latest.revision) return
            val changes = pendingOrInitialize(latest)
            val merged = latest.assignments.filter { it.uid in changes } +
                server.filterNot { it.uid in changes }
            if (merged != latest.assignments) local.saveAll(merged)
        }
    }

    private suspend fun pendingOrInitialize(snapshot: AssignmentSnapshot): Map<AssignmentId, PendingChange> =
        pending.read() ?: snapshot.assignments.associate { it.uid to PendingChange.Save }.also { pending.write(it) }

    private suspend fun trySync(request: suspend () -> Unit): Boolean = try {
        request()
        true
    } catch (error: IOException) {
        logger.warn("Synchronization unavailable ({})", error.javaClass.simpleName)
        false
    } catch (_: SecurityException) {
        logger.warn("Synchronization storage unavailable")
        false
    }

    private companion object {
        val logger = LoggerFactory.getLogger("AssignmentRepository")
    }
}
