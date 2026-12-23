package io.github.bbasinsk.http.ktor3

import io.github.bbasinsk.http.ContentType as KatalystContentType
import io.github.bbasinsk.http.Http
import io.github.bbasinsk.http.avro.avro
import io.github.bbasinsk.http.header
import io.github.bbasinsk.http.query
import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.default
import io.github.bbasinsk.schema.java.instant
import io.github.bbasinsk.schema.optional
import io.github.bbasinsk.schema.transform
import io.github.bbasinsk.tuple.tupleValues
import io.ktor.client.request.*
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.testing.*
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.apache.avro.generic.GenericDatumReader
import org.apache.avro.generic.GenericDatumWriter
import org.apache.avro.io.DecoderFactory
import org.apache.avro.io.EncoderFactory
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.apache.avro.Schema as AvroSchema

class KtorAdapterTest {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    // Also a compile check: with Error = Any?, error(value) must resolve to the typed
    // overload, not be ambiguous with ResponseScope's wrong-type guard.
    @Test
    fun errorWorksForAnEndpointWhoseErrorTypeIsNullableAny() = testApplication {
        val api = Http.get { Root / "validate" }
            .output { status(Ok) { plain { string() } } }
            .error { case<Any?, String>(BadRequest) { plain { string() } } }

        application {
            endpoints {
                handle(api) { error("bad input") }
            }
        }

        val response = client.get("/validate")

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("bad input", response.bodyAsText())
    }

    @Test
    fun parameterFailuresReturnAllErrorsWithoutCallingHandler() = testApplication {
        var handledRequests = 0
        val api = Http.get {
            Root / "users" / param("id") { int() } / "active" / param("active") { boolean() }
        }
            .query { schema("page") { int() } }
            .query { schema("ids") { list(int()) } }
            .header { schema("X-Version") { long() } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api) {
                    handledRequests++
                    success("accepted")
                }
            }
        }

        val response = client.get(
            "/users/private-id/active/private-active?page=private-page&ids=private-first&ids=3&ids=private-third"
        ) {
            header("X-Version", "private-header")
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals(ContentType.Application.Json, response.contentType()?.withoutParameters())
        val body = response.bodyAsText()
        val errors = Json.parseToJsonElement(body).jsonArray.map { it.jsonObject }
        assertEquals(
            listOf(
                Triple("Path", "id", null),
                Triple("Path", "active", null),
                Triple("Query", "page", null),
                Triple("Query", "ids", 0),
                Triple("Query", "ids", 2),
                Triple("Header", "X-Version", null)
            ),
            errors.map {
                Triple(
                    it.getValue("source").jsonPrimitive.content,
                    it.getValue("name").jsonPrimitive.content,
                    it["index"]?.jsonPrimitive?.intOrNull
                )
            }
        )
        assertContains(errors[0].getValue("message").jsonPrimitive.content, "Int")
        assertContains(errors[1].getValue("message").jsonPrimitive.content, "Boolean")
        assertContains(errors[5].getValue("message").jsonPrimitive.content, "Long")
        assertFalse(body.contains("private-"))
        assertEquals(0, handledRequests)

        val corrected = client.get("/users/42/active/true?page=2&ids=1&ids=3") {
            header("x-version", "99")
        }
        assertEquals(HttpStatusCode.OK, corrected.status)
        assertEquals("accepted", corrected.bodyAsText())
        assertEquals(1, handledRequests)

        val missingPath = client.get("/users/42/active?page=2&ids=1") {
            header("X-Version", "99")
        }
        assertEquals(HttpStatusCode.BadRequest, missingPath.status)
        val missingError = Json.parseToJsonElement(missingPath.bodyAsText()).jsonArray.single().jsonObject
        assertEquals("Path", missingError.getValue("source").jsonPrimitive.content)
        assertEquals("active", missingError.getValue("name").jsonPrimitive.content)
        assertEquals(1, handledRequests)
    }

    @Test
    fun headerParameterNamesAreCaseInsensitiveAndMissingValuesReturnBadRequest() = testApplication {
        val api = Http.get { Root / "recipe" }
            .header { schema("Content-Location") { string() } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api) { request -> success(request.params) }
            }
        }

        val parsed = client.get("/recipe") {
            header("content-location", "https://example.com/recipe")
        }
        val missing = client.get("/recipe")

        assertEquals(HttpStatusCode.OK, parsed.status)
        assertEquals("https://example.com/recipe", parsed.bodyAsText())
        assertEquals(HttpStatusCode.BadRequest, missing.status)
        val error = Json.parseToJsonElement(missing.bodyAsText()).jsonArray.single().jsonObject
        assertEquals("Header", error.getValue("source").jsonPrimitive.content)
        assertEquals("Content-Location", error.getValue("name").jsonPrimitive.content)
    }

    @Test
    fun unprocessableEntityIsReturnedAsIs() = testApplication {
        data class Input(val value: Int)

        val inputSchema = Schema.record(
            Schema.field(Schema.int(), "value") { value },
            ::Input
        )

        val api = Http.post { Root / "some" / "path" }
            .input { json { inputSchema } }
            .output { status(Ok) { plain { string() } } }

        install(io.ktor.server.plugins.contentnegotiation.ContentNegotiation) {
            json(json)
        }

        application {
            endpoints {
                handle(api) { request ->
                    success("OK")
                }
            }
        }

        val client = createClient {
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) {
                json(json)
            }
        }

        val response = client.post("/some/path") {
            contentType(ContentType.Application.Json)
            setBody("{}")
        }

        // Look at logs: "WARN  io.ktor.test - Expected Int, found null at path: $.value"
        assertEquals(422, response.status.value)
    }

    @Test
    fun multipleQueryParamsAreCollectedAsList() = testApplication {
        val api = Http.get { Root / "some" / "path" }
            .query { schema("name") { list(string()) } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api) { request ->
                    val (names) = tupleValues(request.params)
                    success(names.joinToString(prefix = "[", postfix = "]", separator = ","))
                }
            }
        }

        val response = client.get("/some/path?name=a&name=b&name=c")
        assertEquals("[a,b,c]", response.bodyAsText())
    }

    @Test
    fun pathParamsArePercentDecoded() = testApplication {
        val api = Http.get { Root / "items" / param("since") { instant() } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api) { request ->
                    val (since) = tupleValues(request.params)
                    success(since.toString())
                }
            }
        }

        val response = client.get("/items/2000-01-01T00%3A00%3A00Z")
        assertEquals("2000-01-01T00:00:00Z", response.bodyAsText())
    }

    @Test
    fun multipartFieldsTakeTheirAbsenceRuleOnlyWhenTheirPartIsMissing() = testApplication {
        data class Upload(val name: String, val port: Int, val note: String?)

        val uploadSchema = Schema.record(
            Schema.field(Schema.string(), "name") { name },
            Schema.field(Schema.int().default(42), "port") { port },
            Schema.field(Schema.string().optional(), "note") { note },
            ::Upload
        )

        val api = Http.post { Root / "upload" }
            .input { multipart { uploadSchema } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api) { request -> success(request.input.toString()) }
            }
        }

        val missing = client.submitFormWithBinaryData("/upload", formData { append("name", "x") })
        assertEquals(200, missing.status.value)
        assertEquals("Upload(name=x, port=42, note=null)", missing.bodyAsText())

        val malformed = client.submitFormWithBinaryData("/upload", formData { append("name", "x"); append("port", "abc") })
        assertEquals(422, malformed.status.value)
        assertContains(malformed.bodyAsText(), "port")
    }

    @Test
    fun formAndMultipartRecordsRefuseAConstructorRequireFailure() = testApplication {
        data class Percent(val value: Int) {
            init {
                require(value in 0..100) { "Percent must be in 0..100, was $value" }
            }
        }

        val percentSchema = Schema.record(Schema.field(Schema.int(), "value") { value }, ::Percent)
        val form = Http.post { Root / "form" }
            .input { formUrlEncoded { percentSchema } }
            .output { status(Ok) { plain { string() } } }
        val upload = Http.post { Root / "upload" }
            .input { multipart { percentSchema } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(form) { request -> success(request.input.toString()) }
                handle(upload) { request -> success(request.input.toString()) }
            }
        }

        suspend fun postForm(value: Int) = client.post("/form") {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("value=$value")
        }

        val validForm = postForm(42)
        assertEquals(200, validForm.status.value)
        assertEquals("Percent(value=42)", validForm.bodyAsText())

        val refusedForm = postForm(101)
        assertEquals(422, refusedForm.status.value)
        assertContains(refusedForm.bodyAsText(), "Percent must be in 0..100, was 101")

        val validUpload = client.submitFormWithBinaryData("/upload", formData { append("value", "42") })
        assertEquals(200, validUpload.status.value)
        assertEquals("Percent(value=42)", validUpload.bodyAsText())

        val refusedUpload = client.submitFormWithBinaryData("/upload", formData { append("value", "101") })
        assertEquals(422, refusedUpload.status.value)
        assertContains(refusedUpload.bodyAsText(), "Percent must be in 0..100, was 101")
    }

    @Test
    fun formUrlEncodedRequestIsParsed() = testApplication {
        data class FormInput(val name: String, val age: Int)

        val formSchema = Schema.record(
            Schema.field(Schema.string(), "name") { name },
            Schema.field(Schema.int(), "age") { age },
            ::FormInput
        )

        val api = Http.post { Root / "form" }
            .input { formUrlEncoded { formSchema } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api) { request ->
                    success("${request.input.name} is ${request.input.age}")
                }
            }
        }

        val response = client.post("/form") {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("name=John&age=30")
        }

        assertEquals(200, response.status.value)
        assertEquals("John is 30", response.bodyAsText())
    }

    @Test
    fun formUrlEncodedWithOptionalField() = testApplication {
        data class FormInput(val required: String, val optional: String?)

        val formSchema = Schema.record(
            Schema.field(Schema.string(), "required") { required },
            Schema.field(Schema.string().optional(), "optional") { optional },
            ::FormInput
        )

        val api = Http.post { Root / "form" }
            .input { formUrlEncoded { formSchema } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api) { request ->
                    success("required=${request.input.required}, optional=${request.input.optional}")
                }
            }
        }

        val response = client.post("/form") {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("required=hello")
        }

        assertEquals(200, response.status.value)
        assertEquals("required=hello, optional=null", response.bodyAsText())
    }

    @Test
    fun formUrlEncodedWithListField() = testApplication {
        data class FormInput(val tags: List<String>)

        val formSchema = Schema.record(
            Schema.field(Schema.list(Schema.string()), "tags") { tags },
            ::FormInput
        )

        val api = Http.post { Root / "form" }
            .input { formUrlEncoded { formSchema } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api) { request ->
                    success(request.input.tags.joinToString(","))
                }
            }
        }

        val response = client.post("/form") {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("tags=a&tags=b&tags=c")
        }

        assertEquals(200, response.status.value)
        assertEquals("a,b,c", response.bodyAsText())
    }

    @Test
    fun formUrlEncodedWithEmptyValue() = testApplication {
        data class FormInput(val name: String)

        val formSchema = Schema.record(
            Schema.field(Schema.string(), "name") { name },
            ::FormInput
        )

        val api = Http.post { Root / "form" }
            .input { formUrlEncoded { formSchema } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api) { request ->
                    success("name=[${request.input.name}]")
                }
            }
        }

        val response = client.post("/form") {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("name=")
        }

        assertEquals(200, response.status.value)
        assertEquals("name=[]", response.bodyAsText())
    }

    @Test
    fun patchWithJsonInputAndOutput() = testApplication {
        data class Input(val value: String)
        data class Output(val result: String)

        val inputSchema = Schema.record(
            Schema.field(Schema.string(), "value") { value },
            ::Input
        )

        val outputSchema = Schema.record(
            Schema.field(Schema.string(), "result") { result },
            ::Output
        )

        val api = Http.patch { Root / "resource" / param("id") { string() } }
            .input { json { inputSchema } }
            .output { status(Ok) { json { outputSchema } } }

        install(io.ktor.server.plugins.contentnegotiation.ContentNegotiation) {
            json(json)
        }

        application {
            endpoints {
                handle(api) { request ->
                    val (id) = tupleValues(request.params)
                    success(Output("patched-$id-${request.input.value}"))
                }
            }
        }

        val client = createClient {
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) {
                json(json)
            }
        }

        val response = client.patch("/resource/123") {
            contentType(ContentType.Application.Json)
            setBody("""{"value":"test"}""")
        }

        assertEquals(200, response.status.value)
        assertEquals("""{"result":"patched-123-test"}""", response.bodyAsText())
    }

    @Test
    fun patchWithQueryParams() = testApplication {
        val api = Http.patch { Root / "items" }
            .query { schema("id") { string() } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api) { request ->
                    val (id) = tupleValues(request.params)
                    success("updated-$id")
                }
            }
        }

        val response = client.patch("/items?id=abc123")
        assertEquals(200, response.status.value)
        assertEquals("updated-abc123", response.bodyAsText())
    }

    @Test
    fun patchWithFormUrlEncoded() = testApplication {
        data class FormInput(val name: String, val status: String)

        val formSchema = Schema.record(
            Schema.field(Schema.string(), "name") { name },
            Schema.field(Schema.string(), "status") { status },
            ::FormInput
        )

        val api = Http.patch { Root / "update" }
            .input { formUrlEncoded { formSchema } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api) { request ->
                    success("${request.input.name}:${request.input.status}")
                }
            }
        }

        val response = client.patch("/update") {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("name=item&status=active")
        }

        assertEquals(200, response.status.value)
        assertEquals("item:active", response.bodyAsText())
    }

    @Test
    fun jsonInputWithTransformSchema() = testApplication {
        val wrappedStringSchema = Schema.string().transform(::WrappedString) { it.value }

        val api = Http.post { Root / "some" / "path" }
            .input { json { wrappedStringSchema } }
            .output { status(Ok) { plain { string() } } }

        install(io.ktor.server.plugins.contentnegotiation.ContentNegotiation) {
            json(json)
        }

        application {
            endpoints {
                handle(api) { request ->
                    success("wrapped:${request.input.value}")
                }
            }
        }

        val client = createClient {
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) {
                json(json)
            }
        }

        val response = client.post("/some/path") {
            contentType(ContentType.Application.Json)
            setBody(""""my-value"""")
        }

        assertEquals(200, response.status.value)
        assertEquals("wrapped:my-value", response.bodyAsText())
    }

    @Test
    fun jsonInputWithTransformRecordSchema() = testApplication {
        val wrappedStringSchema = Schema.string().transform(::WrappedString) { it.value }

        data class Input(val id: WrappedString)

        val inputSchema = Schema.record(
            Schema.field(wrappedStringSchema, "id") { id },
            ::Input
        )

        val api = Http.post { Root / "some" / "path" }
            .input { json { inputSchema } }
            .output { status(Ok) { plain { string() } } }

        install(io.ktor.server.plugins.contentnegotiation.ContentNegotiation) {
            json(json)
        }

        application {
            endpoints {
                handle(api) { request ->
                    success("wrapped:${request.input.id.value}")
                }
            }
        }

        val client = createClient {
            install(io.ktor.client.plugins.contentnegotiation.ContentNegotiation) {
                json(json)
            }
        }

        val response = client.post("/some/path") {
            contentType(ContentType.Application.Json)
            setBody("""{"id":"my-value"}""")
        }

        assertEquals(200, response.status.value)
        assertEquals("wrapped:my-value", response.bodyAsText())
    }

    @Test
    fun bytesWithContentTypeJsonIsWrittenVerbatimAsApplicationJson() = testApplication {
        val api = Http.get { Root / "openapi.json" }
            .output { status(Ok) { bytes(KatalystContentType.Json) } }

        val rawJson = """{"openapi":"3.0.0","info":{"title":"t","version":"1"}}"""

        application {
            endpoints {
                handle(api) { _ -> success(rawJson.encodeToByteArray()) }
            }
        }

        val response = createClient { }.get("/openapi.json")

        assertEquals(200, response.status.value)
        assertEquals(
            ContentType.Application.Json,
            response.contentType()?.withoutParameters()
        )
        // The body is written verbatim — not base64-encoded through Schema.Bytes' JSON codec.
        assertEquals(rawJson, response.bodyAsText())
    }

    @Test
    fun avroBodyIsPlainAvroAndAMalformedOneIsInvalidInput() = testApplication {
        val api = Http.post { Root / "echo" }
            .input { avro { string() } }
            .output { status(Ok) { avro { string() } } }
        val received = mutableListOf<String>()

        application {
            endpoints {
                handle(api) { success(it.input.also(received::add)) }
            }
        }

        val avroString = AvroSchema.create(AvroSchema.Type.STRING)
        val written = ByteArrayOutputStream().also { out ->
            val encoder = EncoderFactory.get().binaryEncoder(out, null)
            GenericDatumWriter<Any>(avroString).write("Ada", encoder)
            encoder.flush()
        }.toByteArray()
        val response = client.post("/echo") { setBody(written) }

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("avro/binary", response.contentType().toString())
        val body = response.bodyAsBytes()
        assertContentEquals(byteArrayOf(0x06, 0x41, 0x64, 0x61), body)
        val read = GenericDatumReader<Any>(avroString).read(null, DecoderFactory.get().binaryDecoder(body, null))
        assertEquals("Ada", read.toString())
        assertEquals(listOf("Ada"), received)

        val withOldPrefix = byteArrayOf(0, 0, 0, 0, 1) + written
        listOf(byteArrayOf(), written.copyOf(3), withOldPrefix).forEach { malformed ->
            assertEquals(HttpStatusCode.UnprocessableEntity, client.post("/echo") { setBody(malformed) }.status)
        }
        assertEquals(listOf("Ada"), received)
    }
}

@JvmInline
value class WrappedString(val value: String)
