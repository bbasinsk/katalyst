package io.github.bbasinsk.http.ktor2

import io.github.bbasinsk.http.Http
import io.github.bbasinsk.http.header
import io.github.bbasinsk.http.openapi.Info
import io.github.bbasinsk.http.query
import io.github.bbasinsk.schema.Schema
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.ContentType.Application.FormUrlEncoded
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KtorAdapterTest {
    @Test
    fun formRecordRefusesAConstructorRequireFailure() = testApplication {
        data class Percent(val value: Int) {
            init {
                require(value in 0..100) { "Percent must be in 0..100, was $value" }
            }
        }

        val api = Http.post { Root / "form" }
            .input { formUrlEncoded { Schema.record(Schema.field(Schema.int(), "value") { value }, ::Percent) } }
            .output { status(Ok) { plain { string() } } }

        var handledRequests = 0
        application {
            endpoints {
                handle(api) { request ->
                    handledRequests++
                    success(request.input.toString())
                }
            }
        }

        suspend fun postForm(value: Int) = client.post("/form") {
            contentType(FormUrlEncoded)
            setBody("value=$value")
        }

        val valid = postForm(42)
        assertEquals(HttpStatusCode.OK, valid.status)
        assertEquals("Percent(value=42)", valid.bodyAsText())

        // The 422 error body needs ContentNegotiation, which this test app does not install, so Ktor answers 406.
        val refused = postForm(101)
        assertEquals(1, handledRequests)
        assertTrue(refused.status.value in 400..499, "expected a client error, got ${refused.status}")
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
    fun openApiSpecIsServedWithoutContentNegotiation() = testApplication {
        application {
            endpoints {
                openApi(info = Info(title = "Docs", version = "1.0.0"))
                handle(Http.get { Root / "recipe" }.output { status(Ok) { plain { string() } } }) { success("soup") }
            }
        }

        val spec = client.get("/openapi.json")
        assertEquals(HttpStatusCode.OK, spec.status)
        assertEquals(ContentType.Application.Json, spec.contentType()?.withoutParameters())
        assertContains(Json.parseToJsonElement(spec.bodyAsText()).jsonObject.getValue("paths").jsonObject, "/recipe")
        assertContains(client.get("/redoc").bodyAsText(), "spec-url='/openapi.json'")
    }
}
