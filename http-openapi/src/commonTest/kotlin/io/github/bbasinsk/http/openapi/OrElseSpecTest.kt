package io.github.bbasinsk.http.openapi

import io.github.bbasinsk.http.Http
import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.optional
import io.github.bbasinsk.schema.orElse
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.encodeToJsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OrElseSpecTest {
    private val info = Info(title = "API", version = "1.0.0")
    private val prefix = "io.github.bbasinsk.http.openapi."
    private fun ref(name: String) = SchemaObject(ref = "#/components/schemas/$prefix$name")

    private val ping: Schema<Frame.Ping> = with(Schema) { record(field(int(), "sequence") { sequence }, Frame::Ping) }
    private val known: Schema<Frame> = with(Schema) { union(case(ping, "Ping")) }
    private val unknown: Schema<Frame.Unknown> = with(Schema) { record(field(string(), "topic") { topic }, Frame::Unknown) }
    private val open: Schema<Frame> = known.orElse(unknown) { it }

    private val knownInline = SchemaObject(
        type = "object",
        oneOf = listOf(ref("Frame.PingWithDiscriminator")),
        discriminator = DiscriminatorObject("type", mapOf("Ping" to "#/components/schemas/${prefix}Frame.PingWithDiscriminator")),
    )

    private fun responseSchema(body: Schema<*>): SchemaObject {
        val spec = listOf(Http.get { Root / "frames" }.output { status(Ok) { json { body } } }).toOpenApiSpec(info)
        return spec.paths.getValue("/frames").getValue("get").responses.getValue("200").content!!.getValue("application/json").schema
    }

    @Test
    fun `open union response body lists its cases and its fallback`() {
        val http = Http.get { Root / "frames" }.output { status(Ok) { json { open } } }
        val spec = listOf(http).toOpenApiSpec(info)

        assertEquals(knownInline.copy(fallbacks = listOf(ref("Frame.Unknown"))), responseSchema(open))
        assertEquals(
            setOf("Frame", "Frame.Ping", "Frame.PingWithDiscriminator", "Frame.Unknown").map { prefix + it }.toSet(),
            spec.components.schemas.keys
        )
        assertEquals(mapOf("topic" to SchemaObject(type = "string")), spec.components.schemas.getValue("${prefix}Frame.Unknown").properties)
        val body = OpenApiJson.encodeToJsonElement(spec).toString()
        assertEquals(
            """"x-katalyst-fallbacks":[{"${'$'}ref":"#/components/schemas/${prefix}Frame.Unknown"}]""",
            Regex(""""x-katalyst-fallbacks":\[[^]]*]""").find(body)?.value
        )
    }

    @Test
    fun `optional open union property is nullable and lists its fallback`() {
        val holder: Schema<Holder> = with(Schema) { record(field(open.optional(), "frame") { frame }, ::Holder) }
        val spec = listOf(Http.get { Root / "frames" }.output { status(Ok) { json { holder } } }).toOpenApiSpec(info)

        assertEquals(
            knownInline.copy(nullable = true, fallbacks = listOf(ref("Frame.Unknown"))),
            spec.components.schemas.getValue("${prefix}Holder").properties!!.getValue("frame")
        )
        assertTrue("${prefix}Frame.Unknown" in spec.components.schemas)
    }

    @Test
    fun `closed union has no fallbacks`() {
        val json = OpenApiJson.encodeToString(
            listOf(Http.get { Root / "frames" }.output { status(Ok) { json { known } } }).toOpenApiSpec(info)
        )
        assertFalse("x-katalyst" in json)
        assertEquals(ref("Frame"), responseSchema(known))
    }

    @Test
    fun `orElse on a primitive lists its fallback`() {
        val number: Schema<Double> = with(Schema) { double().orElse(string()) { it.toDouble() } }
        assertEquals(
            SchemaObject(type = "number", format = "double", fallbacks = listOf(SchemaObject(type = "string"))),
            responseSchema(number)
        )
    }

    @Test
    fun `chained orElse lists fallbacks in the order a decoder tries them`() {
        val number: Schema<Double> = with(Schema) {
            double().orElse(long()) { it.toDouble() }.orElse(string()) { it.toDouble() }
        }
        assertEquals(
            SchemaObject(
                type = "number",
                format = "double",
                fallbacks = listOf(SchemaObject(type = "integer", format = "int64"), SchemaObject(type = "string"))
            ),
            responseSchema(number)
        )
    }

    @Test
    fun `gemini output has no fallbacks`() {
        assertEquals(
            known.toSchemaObject(OutputOptions.gemini),
            open.toSchemaObject(OutputOptions.gemini)
        )
    }
}

private sealed interface Frame {
    data class Ping(val sequence: Int) : Frame
    data class Unknown(val topic: String) : Frame
}

private data class Holder(val frame: Frame?)
