package com.klein.studentplanner.data

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.klein.studentplanner.data.network.REVISION_HEADER
import com.klein.studentplanner.data.network.RetrofitAssignmentRemoteDataSource
import com.klein.studentplanner.data.network.StorageObjectDto
import com.klein.studentplanner.data.network.todoApi
import com.klein.studentplanner.data.network.todoHttpClient
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.serialization.json
import com.klein.studentplanner.storage.FileStorage
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TodoNetworkTest {
    @get:Rule val folder = TemporaryFolder()
    @get:Rule val server = MockWebServer()
    private val gson = Gson()
    private val clock = Clock.fixed(Instant.parse("2026-12-07T12:00:00Z"), ZoneOffset.UTC)
    private val base get() = server.url("/todo/")
    private val item = Assignment(
        subject = "Физика",
        text = "Проверить «кавычки» и\nперенос строки",
        importance = Importance.HIGH,
        color = AssignmentColor(0x711234),
        deadline = Instant.parse("2027-01-05T23:59:59.999Z"),
    )

    @Test
    fun loadsListAndSingleObjectWithBearerAndSkipsForeignPayload() = runTest {
        val unknown = wire(item).copy(payload = JsonParser.parseString("42"))
        val mismatch = wire(item.copy(uid = AssignmentId.generate())).copy(
            payload = wire(item).payload,
        )
        list(7, unknown, mismatch, wire(item))
        objectResponse(7, wire(item))
        val remote = remote()
        assertEquals(listOf(item), remote.loadAll())
        assertEquals(item, remote.get(item.uid))
        request("GET", "objects")
        request("GET", "objects/${item.uid}")
    }

    @Test
    fun createsUpdatesAndDeletesWithSequentialRevisionsAndCorrectEpochUnits() = runTest {
        val done = item.copy(isDone = true)
        val now = clock.instant().epochSecond
        list(7)
        objectResponse(8, wire(item, createdAt = now - 20))
        objectResponse(9, wire(done, createdAt = now - 20))
        objectResponse(10, wire(done, createdAt = now - 20))
        val remote = remote()
        remote.upsert(item)
        remote.upsert(done)
        remote.delete(item.uid)

        request("GET", "objects")
        val created = readBody(request("POST", "objects", 7))
        assertEquals(item.uid.toString(), created["id"].asString)
        assertEquals(now, created["created_at"].asLong)
        assertEquals(now, created["changed_at"].asLong)
        assertEquals("installation-test", created["last_updated_by"].asString)
        val payload = created.getAsJsonObject("payload")
        assertEquals(item.text, payload["text"].asString)
        assertEquals(requireNotNull(item.deadline).toEpochMilli(), payload["deadline"].asLong)
        assertEquals(item.color.toHex(), payload["color"].asString)

        val updated = readBody(request("PUT", "objects/${item.uid}", 8))
        assertEquals(now - 20, updated["created_at"].asLong)
        assertTrue(updated.getAsJsonObject("payload")["isDone"].asBoolean)
        request("DELETE", "objects/${item.uid}", 9)
    }

    @Test
    fun serializesConcurrentMutationsWithNewRevisionForEachOne() = runTest {
        val other = item.copy(uid = AssignmentId.generate(), text = "Другая запись")
        list(21)
        objectResponse(22, wire(item))
        objectResponse(23, wire(other))
        val remote = remote()
        val first = async(start = CoroutineStart.UNDISPATCHED) { remote.upsert(item) }
        val second = async(start = CoroutineStart.UNDISPATCHED) { remote.upsert(other) }
        first.await()
        second.await()
        request("GET", "objects")
        assertEquals(item.uid.toString(), readBody(request("POST", "objects", 21))["id"].asString)
        assertEquals(other.uid.toString(), readBody(request("POST", "objects", 22))["id"].asString)
    }

    @Test
    fun stalePostReconcilesTargetWithLatestListThenUpdatesItOnce() = runTest {
        val fromOtherDevice = item.copy(text = "Версия другого клиента")
        list(11)
        error(400, "unsynchronizedData")
        list(12, wire(fromOtherDevice, createdAt = 900))
        objectResponse(13, wire(item, createdAt = 900))
        remote().upsert(item)

        request("GET", "objects")
        request("POST", "objects", 11)
        request("GET", "objects")
        val body = readBody(request("PUT", "objects/${item.uid}", 12))
        assertEquals(item.text, body.getAsJsonObject("payload")["text"].asString)
        assertEquals(900L, body["created_at"].asLong)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun repeatedRevisionConflictIsBoundedAndOther400DoesNotRetry() = runTest {
        list(1)
        error(400, "unsynchronizedData")
        list(2)
        error(400, "unsynchronizedData")
        val remote = remote()
        assertIo { remote.upsert(item) }
        assertEquals(4, server.requestCount)

        list(2)
        error(400, "Missing X-Last-Known-Revision header")
        assertIo { remote.upsert(item) }
        assertEquals(6, server.requestCount)
    }

    @Test
    fun rejectsUnauthorizedAndServerErrorAndDoesNotRedirectBearer() = runTest {
        error(401, "Unauthorized")
        error(500, "Internal Server Error")
        server.enqueue(MockResponse().setResponseCode(307).addHeader("Location", server.url("/unrelated")))
        val remote = remote()
        assertIo { remote.loadAll() }
        assertIo { remote.loadAll() }
        assertIo { remote.loadAll() }
        repeat(3) { request("GET", "objects") }
        assertEquals(3, server.requestCount)
    }

    @Test
    fun missingCredentialMakesNoHttpRequest() = runTest {
        assertIo { remote(todoHttpClient(base) { null }).loadAll() }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun disconnectSurfacesAsIOException() = runTest {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertIo { remote().loadAll() }
    }

    @Test
    fun cancellationCancelsOkHttpCall() = runTest {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val cancellation = CountDownLatch(1)
        val client = todoHttpClient(base) { "test-credential" }.newBuilder()
            .eventListener(object : EventListener() {
                override fun canceled(call: Call) {
                    cancellation.countDown()
                }
            }).build()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { remote(client).loadAll() }
        request("GET", "objects")
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertTrue(cancellation.await(3, TimeUnit.SECONDS))
    }

    @Test
    fun failedSaveSurvivesProcessRestartAndRemoteLoadThenSucceedsOnManualRetry() = runTest {
        val file = folder.root.resolve("assignments.json")
        val journal = folder.root.resolve("pending.txt")
        val dispatcher = StandardTestDispatcher(testScheduler)
        fun repository() = CachedAssignmentRepository(
            FileAssignmentLocalDataSource(FileStorage(clock), file, dispatcher, ::emptyList),
            remote(),
            FilePendingAssignmentChanges(journal, dispatcher),
        )
        val repo = repository()
        val edited = item.copy(text = "Сохранённая правка")
        val other = item.copy(uid = AssignmentId.generate(), text = "С сервера")
        list(2, wire(item))
        assertTrue(repo.refreshFromBackend())
        assertEquals(item, repo.getAssignment(item.uid))
        error(500, "Internal Server Error")
        val results = repo.write(AssignmentChange.Save(edited)).toList()
        assertEquals(listOf(edited), (results.first() as WriteProgress.Persisted).snapshot.assignments)
        assertEquals(WriteProgress.Synchronized(false), results.last())

        val restarted = repository()
        list(3, wire(item), wire(other))
        assertTrue(restarted.refreshFromBackend())
        assertEquals(setOf(edited, other), restarted.load().assignments.toSet())
        objectResponse(4, wire(edited))
        list(4, wire(edited), wire(other))
        assertTrue(restarted.retryNetwork())
        assertEquals(setOf(edited, other), restarted.load().assignments.toSet())
        assertTrue(journal.readText().isEmpty())

        request("GET", "objects")
        request("PUT", "objects/${item.uid}", 2)
        request("GET", "objects")
        request("PUT", "objects/${item.uid}", 3)
        request("GET", "objects")
    }

    @Test
    fun failedDeletionRemainsHiddenAcrossRestartUntilManualRetry() = runTest {
        val file = folder.root.resolve("assignments.json")
        val journal = folder.root.resolve("pending.txt")
        val dispatcher = StandardTestDispatcher(testScheduler)
        fun repository() = CachedAssignmentRepository(
            FileAssignmentLocalDataSource(FileStorage(clock), file, dispatcher, ::emptyList),
            remote(),
            FilePendingAssignmentChanges(journal, dispatcher),
        )
        val repo = repository()
        list(2, wire(item))
        assertTrue(repo.refreshFromBackend())
        error(500, "Internal Server Error")
        assertEquals(WriteProgress.Synchronized(false), repo.write(AssignmentChange.Delete(item.uid)).toList().last())

        val restarted = repository()
        list(3, wire(item))
        assertTrue(restarted.refreshFromBackend())
        assertTrue(restarted.load().assignments.isEmpty())
        objectResponse(4, wire(item))
        list(4)
        assertTrue(restarted.retryNetwork())
        assertTrue(restarted.load().assignments.isEmpty())
        assertTrue(journal.readText().isEmpty())

        request("GET", "objects")
        request("DELETE", "objects/${item.uid}", 2)
        request("GET", "objects")
        request("DELETE", "objects/${item.uid}", 3)
        request("GET", "objects")
    }

    @Test
    fun anAlreadyAppliedDeletionConvergesOnManualRetryWithoutChangingAnotherObject() = runTest {
        list(1, wire(item))
        error(400, "unsynchronizedData")
        list(2)
        error(404, "Item not found")
        val remote = remote()
        remote.delete(item.uid)
        request("GET", "objects")
        request("DELETE", "objects/${item.uid}", 1)
        request("GET", "objects")
        request("DELETE", "objects/${item.uid}", 2)
    }

    @Test
    fun localWriteRemainsResponsiveAndLateRemoteListCannotReplaceIt() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = CachedAssignmentRepository(
            FileAssignmentLocalDataSource(FileStorage(clock), folder.root.resolve("assignments.json"), dispatcher, ::emptyList),
            remote(),
            FilePendingAssignmentChanges(folder.root.resolve("pending.txt"), dispatcher),
        )
        val old = item.copy(uid = AssignmentId.generate(), text = "Опоздавшая загрузка")
        val edited = item.copy(isDone = true)
        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.method) {
                "GET" -> {
                    entered.complete(Unit)
                    check(release.await(10, TimeUnit.SECONDS))
                    jsonResponse(mapOf("status" to "ok", "objects" to listOf(wire(old)), "revision" to 4))
                }
                "POST" -> jsonResponse(mapOf("status" to "ok", "object" to wire(item), "revision" to 5))
                "PUT" -> jsonResponse(mapOf("status" to "ok", "object" to wire(edited), "revision" to 6))
                else -> MockResponse().setResponseCode(500)
            }
        }
        repo.load()
        val refresh = async { repo.refreshFromBackend() }
        val persisted = CompletableDeferred<AssignmentSnapshot>()
        try {
            entered.await()
            val saving = async {
                repo.write(AssignmentChange.Save(item)).onEach {
                    if (it is WriteProgress.Persisted) persisted.complete(it.snapshot)
                }.toList()
            }
            assertEquals(listOf(item), persisted.await().assignments)
            assertFalse(saving.isCompleted)
            val completionPersisted = CompletableDeferred<AssignmentSnapshot>()
            val completing = async {
                repo.write(AssignmentChange.SetDone(item.uid, true)).onEach {
                    if (it is WriteProgress.Persisted) completionPersisted.complete(it.snapshot)
                }.toList()
            }
            assertEquals(listOf(edited), completionPersisted.await().assignments)
            release.countDown()
            assertTrue(refresh.await())
            assertEquals(WriteProgress.Synchronized(true), saving.await().last())
            assertEquals(WriteProgress.Synchronized(true), completing.await().last())
            assertEquals(listOf(edited), repo.load().assignments)
        } finally {
            release.countDown()
        }
        request("GET", "objects")
        request("POST", "objects", 4)
        val completion = readBody(request("PUT", "objects/${item.uid}", 5))
        assertTrue(completion.getAsJsonObject("payload")["isDone"].asBoolean)
    }

    @Test
    fun firstRemoteLoadPreservesExistingLocalCacheWithoutAutomaticallyUploadingIt() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val local = FileAssignmentLocalDataSource(
            FileStorage(clock), folder.root.resolve("assignments.json"), dispatcher, ::emptyList,
        )
        local.save(item)
        val remoteAssignment = item.copy(uid = AssignmentId.generate(), text = "Получено с сервера")
        val repo = CachedAssignmentRepository(
            local, remote(), FilePendingAssignmentChanges(folder.root.resolve("pending.txt"), dispatcher),
        )
        list(2, wire(remoteAssignment))
        assertTrue(repo.refreshFromBackend())
        assertEquals(setOf(item, remoteAssignment), repo.load().assignments.toSet())
        request("GET", "objects")
        assertEquals(1, server.requestCount)
    }

    private fun remote(client: OkHttpClient = todoHttpClient(base) { "test-credential" }) =
        RetrofitAssignmentRemoteDataSource(todoApi(base, client, gson), gson, clock) { "installation-test" }

    private fun wire(assignment: Assignment, createdAt: Long = 1_700_000_000L) = StorageObjectDto(
        assignment.uid.toString(), JsonParser.parseString(assignment.json.toString()),
        createdAt, clock.instant().epochSecond, "origin-test",
    )

    private fun list(revision: Long, vararg items: StorageObjectDto) =
        reply(mapOf("status" to "ok", "objects" to items, "revision" to revision))

    private fun objectResponse(revision: Long, item: StorageObjectDto) =
        reply(mapOf("status" to "ok", "object" to item, "revision" to revision))

    private fun reply(body: Any) = server.enqueue(jsonResponse(body))

    private fun jsonResponse(body: Any) =
        MockResponse().addHeader("Content-Type", "application/json").setBody(gson.toJson(body))

    private fun error(code: Int, message: String) {
        server.enqueue(MockResponse().setResponseCode(code).setBody(gson.toJson(mapOf("errors" to listOf(message)))))
    }

    private fun request(method: String, path: String, revision: Long? = null): RecordedRequest {
        val request = requireNotNull(server.takeRequest(3, TimeUnit.SECONDS))
        assertEquals(method, request.method)
        assertEquals("/todo/$path", request.path)
        assertEquals("Bearer test-credential", request.getHeader("Authorization"))
        assertEquals(revision?.toString(), request.getHeader(REVISION_HEADER))
        return request
    }

    private fun readBody(request: RecordedRequest): JsonObject {
        assertTrue(request.getHeader("Content-Type")?.startsWith("application/json") == true)
        return JsonParser.parseString(request.body.readUtf8()).asJsonObject
    }

    private suspend fun assertIo(block: suspend () -> Unit) {
        try {
            block()
            fail("Expected IOException")
        } catch (_: IOException) {
            // Expected transport or protocol failure.
        }
    }
}
