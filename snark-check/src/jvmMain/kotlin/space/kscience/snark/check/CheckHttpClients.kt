package space.kscience.snark.check

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.buildJsonObject
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.io.path.createDirectories
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText
import kotlin.io.path.writeText

// LLM generated code: the network of the checks of R0-07 T6: a Ktor client, a cache and the date of the data

/** Today in UTC as `YYYY-MM-DD`. */
internal fun utcToday(): String = LocalDate.now(ZoneOffset.UTC).toString()

/**
 * The network through Ktor with the CIO engine. At most [maxConcurrent] requests run at once; a `429 Too Many
 * Requests` answer is retried after a pause ([retries] times), then the request fails, so the check is not run.
 * Redirects are followed.
 */
public class KtorCheckHttp(
    private val maxConcurrent: Int = 5,
    private val retries: Int = 2,
    private val timeoutMillis: Long = 20_000,
    private val today: () -> String = ::utcToday,
) : CheckHttp, AutoCloseable {

    private val client = HttpClient(CIO) {
        install(HttpTimeout) { requestTimeoutMillis = timeoutMillis }
        expectSuccess = false
    }

    private val permits = Semaphore(maxConcurrent)

    private suspend fun request(url: String, call: suspend HttpClient.() -> HttpResponse, body: Boolean): CheckHttpResponse {
        repeat(retries + 1) { attempt ->
            // the body is read under the permit too: at most maxConcurrent transfers at once
            val (status, text, retryAfter) = permits.withPermit {
                val response = client.call()
                val status = response.status.value
                Triple(status, if (body && status != 429) response.bodyAsText() else "", response.headers[HttpHeaders.RetryAfter])
            }
            if (status != 429) return CheckHttpResponse(status, text, today())
            // the server asks to wait: as long as it says, at most a minute
            val seconds = retryAfter?.toLongOrNull()?.coerceIn(1, 60) ?: (2L shl attempt)
            delay(seconds * 1000)
        }
        throw IOException("'$url' answered 429 Too Many Requests ${retries + 1} times")
    }

    override suspend fun get(url: String): CheckHttpResponse =
        request(url, { get(url) { header(HttpHeaders.UserAgent, USER_AGENT) } }, body = true)

    override suspend fun head(url: String): CheckHttpResponse =
        request(url, { head(url) { header(HttpHeaders.UserAgent, USER_AGENT) } }, body = false)

    override fun close(): Unit = client.close()

    public companion object {
        /** A generic client name: a journal gives its contact address to Crossref as `mailto`, not here. */
        public const val USER_AGENT: String = "snark-check"
    }
}

/**
 * Responses of [delegate] kept in [directory] (`.snark/cache/http` of a package) with the date they were
 * received, so that a second run gives the same report without the network. Only definite answers are kept: a
 * success, `404 Not Found` and `410 Gone`. A response older than [maxAgeDays] is requested again.
 */
public class CachedCheckHttp(
    private val delegate: CheckHttp,
    private val directory: Path,
    private val maxAgeDays: Long = 30,
    private val today: () -> String = ::utcToday,
) : CheckHttp {

    private fun file(method: String, url: String): Path = directory.resolve(
        MessageDigest.getInstance("SHA-256").digest("$method $url".toByteArray())
            .joinToString("") { "%02x".format(it) } + ".json"
    )

    private suspend fun cached(method: String, url: String, request: suspend () -> CheckHttpResponse): CheckHttpResponse {
        val file = file(method, url)
        if (file.isRegularFile()) {
            val saved = Json.parseToJsonElement(file.readText()).jsonObject
            val response = CheckHttpResponse(
                saved.getValue("status").jsonPrimitive.int,
                saved.getValue("body").jsonPrimitive.content,
                saved.getValue("date").jsonPrimitive.content,
            )
            val age = ChronoUnit.DAYS.between(LocalDate.parse(response.date), LocalDate.parse(today()))
            if (age <= maxAgeDays) return response
        }
        val response = request()
        if (response.status in 200..299 || response.status == 404 || response.status == 410) {
            directory.createDirectories()
            val saved: JsonObject = buildJsonObject {
                put("url", url)
                put("status", response.status)
                put("date", response.date)
                put("body", response.body)
            }
            // a concurrent run never reads a half-written file
            val temporary = Files.createTempFile(directory, "http", ".tmp")
            temporary.writeText(saved.toString())
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
        }
        return response
    }

    override suspend fun get(url: String): CheckHttpResponse = cached("GET", url) { delegate.get(url) }

    override suspend fun head(url: String): CheckHttpResponse = cached("HEAD", url) { delegate.head(url) }

    public companion object {
        /** The cache directory relative to a package directory. */
        public const val DEFAULT_PATH: String = ".snark/cache/http"
    }
}

/** Records the dates of the responses checks receive: the report gives the oldest as the date of its data. */
internal class RecordingCheckHttp(private val delegate: CheckHttp) : CheckHttp {
    private val mutex = Mutex()
    private val dates = sortedSetOf<String>()

    val oldestDate: String? get() = dates.firstOrNull()

    private suspend fun record(response: CheckHttpResponse) = response.also { mutex.withLock { dates += it.date } }

    override suspend fun get(url: String): CheckHttpResponse = record(delegate.get(url))

    override suspend fun head(url: String): CheckHttpResponse = record(delegate.head(url))
}
