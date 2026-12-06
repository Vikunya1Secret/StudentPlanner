package com.klein.studentplanner.storage

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.serialization.json
import com.klein.studentplanner.serialization.readAssignmentFile
import org.json.JSONArray
import org.slf4j.LoggerFactory
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.Clock
import java.time.Instant
import java.util.Collections

class ExpiredAssignmentException : IOException("Assignment deadline has passed")

/** In-memory assignments with explicit file persistence. Use from one thread at a time. */
class FileStorage(private val clock: Clock = Clock.systemUTC()) {
    private var items = linkedMapOf<AssignmentId, Assignment>()

    val assignments: List<Assignment>
        get() {
            items.removeExpired(clock.instant())
            return Collections.unmodifiableList(ArrayList(items.values))
        }

    fun add(assignment: Assignment) {
        val replaced = items.put(assignment.uid, assignment) != null
        logger.info(if (replaced) "add: replaced assignment" else "add: new assignment")
        items.removeExpired(clock.instant())
    }

    fun find(uid: AssignmentId): Assignment? {
        items.removeExpired(clock.instant())
        return items[uid]
    }

    fun delete(uid: AssignmentId): Boolean {
        items.removeExpired(clock.instant())
        val removed = items.remove(uid) != null
        logger.info("delete: removed={}", removed)
        return removed
    }

    @Throws(IOException::class)
    fun save(file: File) {
        items.removeExpired(clock.instant())
        writeFile(file, items.values)
    }

    /** Atomically writes a new snapshot without changing the current in-memory collection. */
    @Throws(IOException::class)
    fun saveSnapshot(
        file: File,
        assignments: List<Assignment>,
        requiredId: AssignmentId? = null,
    ): List<Assignment> {
        val staged = assignments.associateByTo(linkedMapOf(), Assignment::uid)
        val requiredDeadline = requiredId?.let { staged.getValue(it).deadline }
        val now = clock.instant()
        if (requiredDeadline != null && requiredDeadline <= now) throw ExpiredAssignmentException()
        staged.removeExpired(now)
        writeFile(file, staged.values) {
            if (requiredDeadline != null && requiredDeadline <= clock.instant()) throw ExpiredAssignmentException()
        }
        return Collections.unmodifiableList(ArrayList(staged.values))
    }

    private fun writeFile(file: File, snapshot: Collection<Assignment>, beforeReplace: () -> Unit = {}) {
        logger.info("save: started, count={}", snapshot.size)
        try {
            val json = JSONArray()
            snapshot.forEach { json.put(it.json) }
            val target = file.toPath().toAbsolutePath()
            val directory = target.parent ?: throw IOException("Assignment file must have a parent directory")
            val temporary = Files.createTempFile(directory, ".student-planner-", ".tmp")
            Closeable { Files.deleteIfExists(temporary) }.use {
                Files.newBufferedWriter(temporary, Charsets.UTF_8).use { it.write(json.toString()) }
                beforeReplace()
                Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING)
            }
            logger.info("save: completed, count={}", snapshot.size)
        } catch (failure: IOException) {
            logger.error("save: failed", failure)
            throw failure
        }
    }

    @Throws(IOException::class)
    fun load(file: File): LoadResult {
        logger.info("load: started")
        return try {
            val entries = Files.newBufferedReader(file.toPath(), Charsets.UTF_8).use(::readAssignmentFile)
            restore(entries)
        } catch (_: NoSuchFileException) {
            logger.info("load: file missing")
            LoadResult(false, 0, 0, 0, items.removeExpired(clock.instant()))
        } catch (failure: IOException) {
            logger.error("load: failed", failure)
            throw failure
        }
    }

    private fun restore(entries: List<Assignment?>): LoadResult {
        val loaded = linkedMapOf<AssignmentId, Assignment>()
        var skipped = 0
        var duplicates = 0
        for (assignment in entries) {
            if (assignment == null) {
                skipped++
            } else if (loaded.put(assignment.uid, assignment) != null) {
                duplicates++
            }
        }
        if (skipped > 0) logger.warn("load: skipped invalid records, count={}", skipped)
        if (duplicates > 0) logger.warn("load: replaced duplicate records, count={}", duplicates)
        if (loaded.isEmpty() && skipped > 0) {
            throw IOException("Invalid assignment file: no valid entries in a non-empty array")
        }
        val expired = loaded.removeExpired(clock.instant())
        items = loaded
        logger.info("load: completed, count={}", loaded.size)
        return LoadResult(true, loaded.size, skipped, duplicates, expired)
    }

    private fun MutableMap<AssignmentId, Assignment>.removeExpired(now: Instant): Int {
        val before = size
        values.removeIf { assignment -> assignment.deadline?.let { it <= now } == true }
        val count = before - size
        if (count > 0) logger.info("expiry: removed assignments, count={}", count)
        return count
    }

    private companion object {
        val logger = LoggerFactory.getLogger(FileStorage::class.java)
    }
}
