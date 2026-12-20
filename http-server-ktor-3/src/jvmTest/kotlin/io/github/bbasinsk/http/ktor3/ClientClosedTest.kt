package io.github.bbasinsk.http.ktor3

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.hooks.ResponseSent
import io.ktor.server.application.install
import io.ktor.server.engine.EngineConnectorBuilder
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import java.io.File
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClientClosedTest {

    private class Recorded(val statuses: List<HttpStatusCode>, val errors: List<ILoggingEvent>, val handled: Int)

    private fun withUploadServer(block: (port: Int) -> Unit): Recorded {
        val statuses = CopyOnWriteArrayList<HttpStatusCode>()
        var handled = 0
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val root = LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME) as ch.qos.logback.classic.Logger
        root.addAppender(appender)

        val server = embeddedServer(Netty, configure = {
            connectors.add(EngineConnectorBuilder().apply { port = 0 })
            enableHttp2 = true
            enableH2c = true
        }) {
            install(createApplicationPlugin("RecordStatus") {
                on(ResponseSent) { call -> call.response.status()?.let(statuses::add) }
            })
            endpoints {
                handle(MultipartEndpoints.multiPartList) { request ->
                    handled++
                    success("${request.input.images.size}")
                }
            }
        }.start(wait = false)

        try {
            val port = runBlocking { server.engine.resolvedConnectors().first().port }
            block(port)
            Thread.sleep(500)
        } finally {
            server.stop(0, 0)
            root.detachAppender(appender)
        }
        return Recorded(statuses, appender.list.filter { it.level == Level.ERROR }, handled)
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
        withUploadServer { port ->
            Socket("localhost", port).use { socket ->
                val boundary = "katalyst"
                socket.getOutputStream().apply {
                    write(
                        (
                            "POST /import/recipes HTTP/1.1\r\n" +
                                "Host: localhost\r\n" +
                                "Content-Type: multipart/form-data; boundary=$boundary\r\n" +
                                "Content-Length: 2000000\r\n\r\n" +
                                "--$boundary\r\nContent-Disposition: form-data; name=\"images\"; filename=\"scan.jpg\"\r\n\r\n"
                            ).encodeToByteArray()
                    )
                    write(ByteArray(10_000))
                    flush()
                }
                Thread.sleep(300)
            }
        }.assertClientClosed()
    }
}
