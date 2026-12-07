package com.klein.studentplanner.data.network

import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.klein.studentplanner.data.AssignmentRemoteDataSource
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.serialization.json
import com.klein.studentplanner.serialization.parse
import java.io.IOException
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONException
import org.json.JSONObject
import org.slf4j.LoggerFactory
import retrofit2.HttpException

internal class RetrofitAssignmentRemoteDataSource(
    private val api: TodoApi,
    private val gson: Gson,
    private val clock: Clock,
    private val installationId: suspend () -> String,
) : AssignmentRemoteDataSource {
    private class ServerView(val revision: Long, val objects: Map<String, StorageObjectDto>)

    private val mutex = Mutex()
    private var view: ServerView? = null

    override suspend fun loadAll(): List<Assignment> = request {
        fetch().objects.values.mapNotNull { it.toAssignment() }
    }

    suspend fun get(id: AssignmentId): Assignment? = request {
        val response = try {
            api.get(id.toString())
        } catch (error: HttpException) {
            if (error.code() != 404) throw error
            if ("Item not found" !in errorMessages(error)) throw error
            view = null
            return@request null
        }
        val item = response.checkedObject(id)
        // The single-object response doesn't describe the other IDs at this revision.
        if (response.revision != view?.revision) view = null
        logger.info("method=GET_ITEM status=200 revision={}", response.revision)
        item.toAssignment()
    }

    override suspend fun upsert(assignment: Assignment) = request {
        val id = assignment.uid.toString()
        mutate { current ->
            val previous = current.objects[id]
            val now = clock.instant().epochSecond
            val body = StorageObjectDto(
                id = id,
                payload = JsonParser.parseString(assignment.json.toString()),
                createdAt = previous?.createdAt ?: now,
                changedAt = maxOf(now, previous?.changedAt ?: now),
                lastUpdatedBy = installationId(),
            )
            val response = if (previous == null) api.create(current.revision, body)
                else api.update(id, current.revision, body)
            val stored = response.checkedObject(assignment.uid)
            view = ServerView(response.requireRevision(), current.objects + (id to stored))
            logger.info("method={} status=200 revision={}", if (previous == null) "POST" else "PUT", view?.revision)
        }
    }

    override suspend fun delete(id: AssignmentId) = request {
        mutate { current ->
            val response = try {
                api.delete(id.toString(), current.revision)
            } catch (error: HttpException) {
                if (error.code() != 404) throw error
                val messages = errorMessages(error)
                if (id.toString() in current.objects || "Item not found" !in messages) throw error
                return@mutate
            }
            response.checkedObject(id)
            view = ServerView(response.requireRevision(), current.objects - id.toString())
            logger.info("method=DELETE status=200 revision={}", view?.revision)
        }
    }

    private suspend fun fetch(): ServerView {
        val response = api.list()
        val revision = response.revision
            ?.takeIf { it >= 0 && response.status == "ok" }
            ?: throw IOException("Invalid backend list response")
        val objects = response.objects?.filterNotNull() ?: throw IOException("Missing backend object list")
        return ServerView(revision, objects.mapNotNull { item ->
            val id = parseId(item.id) ?: return@mapNotNull null
            id.toString() to item
        }.toMap()).also {
            view = it
            logger.info("method=GET status=200 revision={}", revision)
        }
    }

    private suspend fun mutate(operation: suspend (ServerView) -> Unit) {
        try {
            operation(view ?: fetch())
        } catch (error: HttpException) {
            if (error.code() != 400 || "unsynchronizedData" !in errorMessages(error)) throw error
            logger.info("revision conflict; fetching current objects")
            operation(fetch())
        }
    }

    private suspend fun <T> request(block: suspend () -> T): T = mutex.withLock {
        try {
            block()
        } catch (error: HttpException) {
            view = null
            error.response()?.errorBody()?.close()
            logger.warn("backend HTTP status={}", error.code())
            throw IOException("Backend HTTP ${error.code()}")
        } catch (_: JsonParseException) {
            view = null
            throw IOException("Invalid backend JSON")
        } catch (cancelled: CancellationException) {
            view = null
            throw cancelled
        } catch (error: IOException) {
            view = null
            throw error
        }
    }

    private fun errorMessages(error: HttpException): List<String> =
        error.response()?.errorBody()?.use { body ->
            try {
                gson.fromJson(body.charStream(), ApiError::class.java)?.errors.orEmpty()
            } catch (_: JsonParseException) {
                emptyList()
            }
        }.orEmpty()

    private fun ObjectResponse.requireRevision(): Long =
        revision?.takeIf { it >= 0 && status == "ok" } ?: throw IOException("Invalid backend revision")

    private fun ObjectResponse.checkedObject(id: AssignmentId): StorageObjectDto {
        requireRevision()
        return item?.takeIf { parseId(it.id) == id } ?: throw IOException("Unexpected backend object ID")
    }

    private fun StorageObjectDto.toAssignment(): Assignment? {
        val id = parseId(id) ?: return null
        val content = payload ?: return null
        if (!content.isJsonObject || createdAt == null || changedAt == null || lastUpdatedBy.isNullOrBlank()) return null
        return try {
            Assignment.parse(JSONObject(content.toString()))?.takeIf { it.uid == id }
        } catch (_: JSONException) {
            null
        }
    }

    private fun parseId(value: String?): AssignmentId? = value?.let(AssignmentId::parse)

    private companion object {
        val logger = LoggerFactory.getLogger("TodoBackend")
    }
}
