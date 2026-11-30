package com.klein.studentplanner.storage

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.serialization.json
import com.klein.studentplanner.serialization.parse
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONParserConfiguration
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

/** In-memory assignments with explicit file persistence. Use from one thread at a time. */
class FileStorage(private val clock: Clock = Clock.systemUTC()) {
    private var items = linkedMapOf<AssignmentId, Assignment>()

    val assignments: List<Assignment>
        get() {
            items.removeExpired(clock.instant())
            return Collections.unmodifiableList(ArrayList(items.values))
        }

    fun add(assignment: Assignment) {
        items[assignment.uid] = assignment
        items.removeExpired(clock.instant())
    }

    fun find(uid: AssignmentId): Assignment? {
        items.removeExpired(clock.instant())
        return items[uid]
    }

    fun delete(uid: AssignmentId): Boolean {
        items.removeExpired(clock.instant())
        return items.remove(uid) != null
    }

    @Throws(IOException::class)
    fun save(file: File) {
        items.removeExpired(clock.instant())
        val json = JSONArray()
        items.values.forEach { json.put(it.json) }
        val target = file.toPath().toAbsolutePath()
        val directory = target.parent ?: throw IOException("Assignment file must have a parent directory: $target")
        val temporary = Files.createTempFile(directory, ".student-planner-", ".tmp")
        Closeable { Files.deleteIfExists(temporary) }.use {
            Files.newBufferedWriter(temporary, Charsets.UTF_8).use { it.write(json.toString()) }
            Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING)
        }
    }

    @Throws(IOException::class)
    fun load(file: File): LoadResult {
        val text = try {
            Files.newBufferedReader(file.toPath(), Charsets.UTF_8).use { it.readText() }
        } catch (_: NoSuchFileException) {
            return LoadResult(false, 0, 0, 0, items.removeExpired(clock.instant()))
        }
        // JSON-java can interpret a raw NUL as the end of input even in strict mode.
        if (text.any { it < ' ' && it != '\t' && it != '\r' && it != '\n' }) {
            throw IOException("Invalid assignment file: unescaped control character")
        }
        val json = try {
            JSONArray(text, JSONParserConfiguration().withStrictMode())
        } catch (failure: JSONException) {
            throw IOException("Invalid assignment file: expected a JSON array", failure)
        }

        val loaded = linkedMapOf<AssignmentId, Assignment>()
        var skipped = 0
        var duplicates = 0
        for (index in 0 until json.length()) {
            val assignment = json.optJSONObject(index)?.let { Assignment.parse(it) }
            if (assignment == null) {
                skipped++
            } else if (loaded.put(assignment.uid, assignment) != null) {
                duplicates++
            }
        }
        if (loaded.isEmpty() && skipped > 0) {
            throw IOException("Invalid assignment file: no valid entries in a non-empty array")
        }
        val expired = loaded.removeExpired(clock.instant())
        items = loaded
        return LoadResult(true, loaded.size, skipped, duplicates, expired)
    }

    private fun MutableMap<AssignmentId, Assignment>.removeExpired(now: Instant): Int {
        val before = size
        values.removeIf { assignment -> assignment.deadline?.let { it <= now } == true }
        return before - size
    }
}
