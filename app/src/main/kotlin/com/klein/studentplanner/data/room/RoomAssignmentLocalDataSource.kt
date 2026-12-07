package com.klein.studentplanner.data.room

import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import com.klein.studentplanner.data.AssignmentLocalDataSource
import com.klein.studentplanner.data.AssignmentSnapshot
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.storage.ExpiredAssignmentException
import com.klein.studentplanner.storage.FileStorage
import java.io.File
import java.io.IOException
import java.time.Clock
import java.util.Collections
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory

internal class RoomAssignmentLocalDataSource(
    private val database: PlannerDatabase,
    private val legacyFile: File,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
    private val samples: () -> List<Assignment>,
) : AssignmentLocalDataSource {
    private val dao = database.assignments()
    private val mutex = Mutex()
    private val snapshots = MutableStateFlow<AssignmentSnapshot?>(null)
    private var initialized = false

    override fun observe(): Flow<AssignmentSnapshot> = flow {
        // Wait for a successful initial load, including the legacy import.
        emit(snapshots.filterNotNull().first())
        emitAll(dao.observeAll().map {
            // Resolve the invalidation under the same lock as explicit reads and writes.
            loadAll()
        }.catch { failure ->
            if (failure !is IOException && failure !is SQLiteException && failure !is SecurityException) throw failure
            logger.warn("Room observation unavailable ({})", failure.javaClass.simpleName)
            emitAll(snapshots.filterNotNull())
        })
    }.distinctUntilChanged()

    override suspend fun loadAll(): AssignmentSnapshot = change { }

    override suspend fun saveAll(assignments: List<Assignment>): AssignmentSnapshot = change {
        dao.clear()
        dao.upsertAll(entities(assignments))
    }

    override suspend fun getById(id: AssignmentId): Assignment? = access {
        val (item, rows) = database.withTransaction {
            dao.deleteExpired(clock.millis())
            dao.find(id.toString())?.toAssignment() to rows()
        }
        publish(rows)
        item
    }

    override suspend fun save(assignment: Assignment): AssignmentSnapshot = change(checkDeadline = {
        verifyDeadline(assignment)
    }) {
        val position = dao.find(assignment.uid.toString())?.sortOrder ?: ((dao.firstPosition() ?: 0L) - 1L)
        dao.upsert(assignment.toEntity(position))
    }

    override suspend fun delete(id: AssignmentId): AssignmentSnapshot = change {
        dao.delete(id.toString())
    }

    override suspend fun setDone(id: AssignmentId, done: Boolean): AssignmentSnapshot = access {
        val assignments = database.withTransaction {
            val item = dao.find(id.toString())?.toAssignment() ?: throw IOException("Assignment is unavailable")
            verifyDeadline(item)
            dao.setDone(id.toString(), done)
            dao.deleteExpired(clock.millis())
            rows().also { verifyDeadline(item) }
        }
        publish(assignments)
    }

    private suspend fun change(
        checkDeadline: () -> Unit = {},
        mutate: suspend () -> Unit,
    ): AssignmentSnapshot = access {
        val assignments = database.withTransaction {
            dao.deleteExpired(clock.millis())
            checkDeadline()
            mutate()
            dao.deleteExpired(clock.millis())
            rows().also { checkDeadline() }
        }
        publish(assignments)
    }

    private fun verifyDeadline(assignment: Assignment) {
        if (assignment.deadline?.let { it <= clock.instant() } == true) throw ExpiredAssignmentException()
    }

    private suspend fun rows() = Collections.unmodifiableList(dao.loadAll().map(AssignmentEntity::toAssignment))

    private fun publish(assignments: List<Assignment>): AssignmentSnapshot {
        val prior = snapshots.value
        if (prior?.assignments == assignments) return prior
        return AssignmentSnapshot((prior?.revision ?: 0L) + 1L, assignments).also { snapshots.value = it }
    }

    private suspend fun initialize() {
        database.withTransaction {
            if (dao.initialization(INITIALIZATION_ID) != null) return@withTransaction
            val (found, assignments) = withContext(io) {
                val reader = FileStorage(clock)
                val present = reader.load(legacyFile).fileFound
                present to if (present) reader.assignments else samples()
            }
            dao.upsertAll(entities(assignments))
            dao.markInitialized(CacheInitialization(INITIALIZATION_ID, found))
        }
    }

    private fun entities(assignments: List<Assignment>): List<AssignmentEntity> =
        assignments.associateBy(Assignment::uid).values.mapIndexed { index, assignment ->
            assignment.toEntity(index.toLong())
        }

    private suspend fun <T> access(block: suspend () -> T): T = mutex.withLock {
        try {
            if (!initialized) {
                initialize()
                initialized = true
            }
            block()
        } catch (failure: SQLiteException) {
            throw IOException("Assignment database is unavailable", failure)
        }
    }

    private companion object {
        val logger = LoggerFactory.getLogger(RoomAssignmentLocalDataSource::class.java)
    }
}
