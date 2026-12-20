package io.github.bbasinsk.http.ktor3

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.github.bbasinsk.http.Http
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancel
import io.ktor.client.plugins.sse.sse
import io.ktor.client.plugins.sse.SSE
import io.github.bbasinsk.schema.transform
import io.github.bbasinsk.schema.Schema
import io.ktor.server.plugins.compression.appliedDecoders
import io.ktor.util.AttributeKey
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.server.application.hooks.ReceiveRequestBytes
import io.ktor.utils.io.jvm.javaio.toInputStream
import java.util.zip.GZIPInputStream
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.flow.flow
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.hooks.ResponseSent
import io.ktor.server.application.install
import io.ktor.server.engine.EngineConnectorBuilder
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.response.respond
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.slf4j.LoggerFactory
import java.io.File
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClientClosedTest {

    private class Recorded(val statuses: List<HttpStatusCode>, val errors: List<ILoggingEvent>, val handled: Int)

    private class Answer(val status: HttpStatusCode, val errors: List<ILoggingEvent>)

    private fun errorLogs(block: () -> Unit): List<ILoggingEvent> {
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val root = LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME) as ch.qos.logback.classic.Logger
        root.addAppender(appender)
        try {
            block()
        } finally {
            root.detachAppender(appender)
        }
        return appender.list.filter { it.level == Level.ERROR }
    }

    private fun withUploadServer(block: (port: Int) -> Unit): Recorded {
        val statuses = CopyOnWriteArrayList<HttpStatusCode>()
        val responded = CountDownLatch(1)
        var handled = 0
        val errors = errorLogs {
            val server = embeddedServer(Netty, configure = {
                connectors.add(EngineConnectorBuilder().apply { port = 0 })
                enableHttp2 = true
                enableH2c = true
            }) {
                install(createApplicationPlugin("RecordStatus") {
                    on(ResponseSent) { call ->
                        call.response.status()?.let(statuses::add)
                        responded.countDown()
                    }
                })
                endpoints {
                    handle(MultipartEndpoints.multiPartList) { request ->
                        handled++
                        success("${request.input.images.size}")
                    }
                    handle(PersonEndpoints.avroPersonEcho) { request ->
                        handled++
                        success(request.input)
                    }
                    handle(transfer) { request ->
                        handled++
                        success(request.input.text)
                    }
                }
            }.start(wait = false)
            try {
                block(runBlocking { server.engine.resolvedConnectors().first().port })
                assertTrue(responded.await(10, TimeUnit.SECONDS), "no response was recorded")
            } finally {
                server.stop(0, 0)
            }
        }
        return Recorded(statuses, errors, handled)
    }

    private data class Transfer(val text: String)

    private val transfer = Http.post { Root / "transfer" }
        .input { formUrlEncoded { Schema.record(Schema.field(Schema.string(), "text") { text }, ::Transfer) } }
        .output { status(Ok) { plain { string() } } }

    private val abandoned = Http.get { Root / "abandoned" }.output { status(Ok) { plain { string() } } }

    private fun answer(routes: HttpEndpoints.() -> Unit): Answer {
        var status: HttpStatusCode? = null
        val errors = errorLogs {
            testApplication {
                application { endpoints(routes) }
                status = client.get("/abandoned").status
            }
        }
        return Answer(checkNotNull(status), errors)
    }

    private fun Answer.assertServerError() {
        assertEquals(HttpStatusCode.InternalServerError, status)
        assertEquals(1, errors.size)
    }

    private fun Recorded.assertClientClosed() {
        assertEquals(0, handled)
        assertEquals(listOf(HttpStatusCode(499, "Client Closed Request")), statuses)
        assertTrue(errors.isEmpty(), "logged errors: ${errors.map { it.formattedMessage }}")
    }

    @Test
    fun `an HTTP 2 upload the client resets is recorded as 499 without an error`() {
        val image = File.createTempFile("scan", ".jpg").apply {
            deleteOnExit()
            writeBytes(ByteArray(2_000_000))
        }
        withUploadServer { port ->
            val curl = ProcessBuilder(
                "curl", "-s", "-o", "/dev/null",
                "--http2-prior-knowledge",
                "--limit-rate", "100k",
                "--max-time", "1",
                "-F", "images=@${image.absolutePath}",
                "http://localhost:$port/import/recipes"
            ).redirectErrorStream(true).start()
            assertTrue(curl.waitFor(10, TimeUnit.SECONDS))
        }.assertClientClosed()
    }

    @Test
    fun `an HTTP 1_1 upload the client drops is recorded as 499 without an error`() {
        val boundary = "katalyst"
        withUploadServer { port ->
            dropUpload(
                port,
                "/import/recipes",
                "multipart/form-data; boundary=$boundary",
                "--$boundary\r\nContent-Disposition: form-data; name=\"images\"; filename=\"scan.jpg\"\r\n\r\n",
            )
        }.assertClientClosed()
    }

    @Test
    fun `an HTTP 1_1 Avro upload the client drops is recorded as 499, not invalid input`() {
        withUploadServer { port -> dropUpload(port, "/person/avro/echo", "avro/binary", "") }.assertClientClosed()
    }

    @Test
    fun `an HTTP 1_1 form post the client drops is recorded as 499, not run on part of the form`() {
        withUploadServer { port ->
            dropUpload(port, "/transfer", "application/x-www-form-urlencoded", "text=transfer+100")
        }.assertClientClosed()
    }

    private fun dropUpload(port: Int, path: String, contentType: String, preamble: String) {
        Socket("localhost", port).use { socket ->
            socket.getOutputStream().apply {
                write(
                    (
                        "POST $path HTTP/1.1\r\n" +
                            "Host: localhost\r\n" +
                            "Content-Type: $contentType\r\n" +
                            "Content-Length: 2000000\r\n\r\n" +
                            preamble
                        ).encodeToByteArray()
                )
                write(ByteArray(10_000))
                flush()
            }
            Thread.sleep(300)
        }
    }

    @Test
    fun `a handler that responds and then cancels itself keeps its response without an error`() {
        val answer = answer {
            handle(abandoned) { request ->
                request.context.respond(HttpStatusCode.Forbidden)
                throw CancellationException("Forbidden")
            }
        }

        assertEquals(HttpStatusCode.Forbidden, answer.status)
        assertTrue(answer.errors.isEmpty(), "logged errors: ${answer.errors.map { it.formattedMessage }}")
    }

    @Test
    fun `a handler that times out while the client waits is a server error, not 499`() {
        answer { handle(abandoned) { withTimeout(10) { awaitCancellation() } } }.assertServerError()
    }

    @Test
    fun `a handler that hits end of input from its own upstream is a server error, not 499`() {
        answer { handle(abandoned) { throw java.io.EOFException("upstream response ended early") } }.assertServerError()
    }

    @Test
    fun `a handler whose upstream connection closes is a server error, not 499`() {
        answer {
            handle(abandoned) { throw java.io.IOException("upstream failed", java.nio.channels.ClosedChannelException()) }
        }.assertServerError()
    }

    private val GunzipRequests = createApplicationPlugin("GunzipRequests") {
        on(ReceiveRequestBytes) { call, body ->
            if (call.request.headers[HttpHeaders.ContentEncoding] != "gzip") body
            else ByteReadChannel(GZIPInputStream(body.toInputStream()).readBytes())
        }
    }

    private val GunzipLikeKtorCompression = createApplicationPlugin("GunzipLikeKtorCompression") {
        on(ReceiveRequestBytes) { call, body ->
            call.attributes.put(AttributeKey<List<String>>("DecompressionListAttribute"), listOf("gzip"))
            check(call.request.appliedDecoders == listOf("gzip"))
            ByteReadChannel(GZIPInputStream(body.toInputStream()).readBytes())
        }
    }

    private fun gzip(text: String) =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.encodeToByteArray()) } }.toByteArray()

    private val echo = Http.post { Root / "echo" }.input { plain { string() } }.output { status(Ok) { plain { string() } } }

    @Test
    fun `a gzip upload the server decompresses is accepted, not mistaken for a drop`() = testApplication {
        application {
            install(GunzipRequests)
            endpoints { handle(echo) { request -> success(request.input) } }
        }
        val response = client.post("/echo") {
            header(HttpHeaders.ContentEncoding, "gzip")
            contentType(ContentType.Text.Plain)
            setBody(gzip("hi"))
        }

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("hi", response.bodyAsText())
    }

    @Test
    fun `a gzip upload Ktor's Compression decoded is accepted after it drops Content-Encoding`() = testApplication {
        application {
            install(GunzipLikeKtorCompression)
            endpoints { handle(echo) { request -> success(request.input) } }
        }

        val response = client.post("/echo") {
            contentType(ContentType.Text.Plain)
            setBody(gzip("hi"))
        }

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("hi", response.bodyAsText())
    }

    @Test
    fun `a chunked upload without a declared length is accepted`() = testApplication {
        application { endpoints { handle(echo) { request -> success(request.input) } } }

        val response = client.post("/echo") {
            contentType(ContentType.Text.Plain)
            setBody(ByteReadChannel("chunked body"))
        }

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("chunked body", response.bodyAsText())
    }

    @Test
    fun `a stream whose own source closes is logged as an error, not mistaken for a client drop`() {
        val stream = Http.get { Root / "stream" }.output { sse(Ok) { plain { string() } } }
        val errors = errorLogs {
            testApplication {
                application {
                    endpoints {
                        handle(stream) {
                            streamingSuccessData(flow<String> {
                                emit("first")
                                throw java.io.IOException("upstream feed closed", java.nio.channels.ClosedChannelException())
                            })
                        }
                    }
                }
                client.get("/stream").bodyAsText()
            }
        }

        assertEquals(1, errors.size, "logged errors: ${errors.map { it.formattedMessage }}")
    }

    @Test
    fun `a stream whose own source times out is logged as an error and tells the client`() {
        val stream = Http.get { Root / "stream" }.output { sse(Ok) { plain { string() } } }
        lateinit var body: String
        val errors = errorLogs {
            testApplication {
                application {
                    endpoints {
                        handle(stream) {
                            streamingSuccessData(flow<String> {
                                emit("first")
                                withTimeout(10) { awaitCancellation() }
                            })
                        }
                    }
                }
                body = client.get("/stream").bodyAsText()
            }
        }

        assertEquals(1, errors.size, "logged errors: ${errors.map { it.formattedMessage }}")
        assertTrue("event: error" in body, body)
    }

    @Test
    fun `a stream the client leaves logs no error`() {
        val stream = Http.get { Root / "stream" }.output { sse(Ok) { plain { string() } } }
        val errors = errorLogs {
            testApplication {
                application {
                    endpoints {
                        handle(stream) {
                            streamingSuccessData(flow<String> {
                                repeat(100) { emit("$it"); delay(20) }
                            })
                        }
                    }
                }
                val client = createClient { install(SSE) }
                var received = 0
                client.sse("/stream") {
                    incoming.collect { if (++received >= 2) cancel() }
                }
                delay(200)
            }
        }

        assertTrue(errors.isEmpty(), "logged errors: ${errors.map { it.formattedMessage }}")
    }

    private fun unencodable(failure: Exception) = Http.get { Root / "abandoned" }
        .output { status(Ok) { json { Schema.string().transform<String, String>({ it }) { throw failure } } } }

    @Test
    fun `a cancellation while writing an unsent response is recorded as 499`() {
        val answer = answer { handle(unencodable(CancellationException("client went away"))) { success("x") } }

        assertEquals(HttpStatusCode(499, "Client Closed Request"), answer.status)
        assertTrue(answer.errors.isEmpty(), "logged errors: ${answer.errors.map { it.formattedMessage }}")
    }

    @Test
    fun `a failure while writing an unsent response is a server error`() {
        answer { handle(unencodable(IllegalStateException("cannot encode"))) { success("x") } }.assertServerError()
    }
}
