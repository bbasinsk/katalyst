package io.github.bbasinsk.http.client.ktor3

import io.github.bbasinsk.http.Http
import io.github.bbasinsk.http.header
import io.github.bbasinsk.http.query
import io.github.bbasinsk.http.render
import io.github.bbasinsk.schema.optional
import io.github.bbasinsk.validation.Validation
import kotlin.test.Test
import kotlin.test.assertEquals

class ParamsRenderTest {

    @Test
    fun `render path with literal segments`() {
        val api = Http.get { Root / "users" / "list" }
        val rendered = api.params.render(Unit)

        assertEquals(listOf("users", "list"), rendered.pathSegments)
        assertEquals(emptyMap(), rendered.queryParams)
        assertEquals(emptyMap(), rendered.headers)
    }

    @Test
    fun `render path with single param`() {
        val api = Http.get { Root / "users" / param("id") { int() } }
        val rendered = api.params.render(42)

        assertEquals(listOf("users", "42"), rendered.pathSegments)
    }

    @Test
    fun `render path with multiple params`() {
        val api = Http.get { Root / "orgs" / param("orgId") { string() } / "users" / param("userId") { int() } }
        val rendered = api.params.render(Pair("acme", 7))

        assertEquals(listOf("orgs", "acme", "users", "7"), rendered.pathSegments)
    }

    @Test
    fun `render query params`() {
        val api = Http.get { Root / "search" }
            .query { schema("q") { string() } }
        val rendered = api.params.render("hello")

        assertEquals(listOf("search"), rendered.pathSegments)
        assertEquals(mapOf("q" to listOf("hello")), rendered.queryParams)
    }

    @Test
    fun `render header params`() {
        val api = Http.get { Root / "data" }
            .header { schema("X-Request-Id") { string() } }
        val rendered = api.params.render("abc-123")

        assertEquals(listOf("data"), rendered.pathSegments)
        assertEquals(mapOf("X-Request-Id" to listOf("abc-123")), rendered.headers)
    }

    @Test
    fun `render optional null header omits from headers`() {
        val api = Http.get { Root / "data" }
            .header { schema("X-Request-Id") { string().optional() } }
        val rendered = api.params.render(null)

        assertEquals(listOf("data"), rendered.pathSegments)
        assertEquals(emptyMap(), rendered.headers)
    }

    @Test
    fun `render combined path, query, and header params`() {
        val api = Http.get { Root / "users" / param("id") { int() } }
            .query { schema("page") { int() } }
            .header { schema("X-Auth") { string() } }

        // Type is Pair<Pair<Int, Int>, String>
        val rendered = api.params.render(Pair(Pair(42, 1), "token"))

        assertEquals(listOf("users", "42"), rendered.pathSegments)
        assertEquals(mapOf("page" to listOf("1")), rendered.queryParams)
        assertEquals(mapOf("X-Auth" to listOf("token")), rendered.headers)
    }

    @Test
    fun `render optional null query param omits from query params`() {
        val api = Http.get { Root / "items" }
            .query { schema("cursor") { string().optional() } }
        val rendered = api.params.render(null)

        assertEquals(listOf("items"), rendered.pathSegments)
        assertEquals(emptyMap(), rendered.queryParams)
    }

    @Test
    fun `render optional present query param includes in query params`() {
        val api = Http.get { Root / "items" }
            .query { schema("cursor") { string().optional() } }
        val rendered = api.params.render("abc123")

        assertEquals(listOf("items"), rendered.pathSegments)
        assertEquals(mapOf("cursor" to listOf("abc123")), rendered.queryParams)
    }

    @Test
    fun `render multiple optional query params omits only null ones`() {
        val api = Http.get { Root / "items" }
            .query { schema("cursor") { string().optional() } }
            .query { schema("limit") { int() } }
        val rendered = api.params.render(Pair(null, 30))

        assertEquals(listOf("items"), rendered.pathSegments)
        assertEquals(mapOf("limit" to listOf("30")), rendered.queryParams)
    }

    @Test
    fun `render list query params`() {
        val api = Http.get { Root / "filter" }
            .query { schema("tags") { list(string()) } }
        val rendered = api.params.render(listOf("a", "b", "c"))

        assertEquals(mapOf("tags" to listOf("a", "b", "c")), rendered.queryParams)
    }

    @Test
    fun `render roundtrip - parse then render yields original values`() {
        val api = Http.get { Root / "orgs" / param("orgId") { string() } / "users" / param("userId") { int() } }
            .query { schema("page") { int() } }

        val originalParams = Pair(Pair("acme", 7), 2)
        val rendered = api.params.render(originalParams)

        assertEquals(listOf("orgs", "acme", "users", "7"), rendered.pathSegments)
        assertEquals(mapOf("page" to listOf("2")), rendered.queryParams)

        val parsed = api.params.parse(
            rawPath = rendered.pathSegments.toMutableList(),
            rawHeaders = rendered.headers,
            rawQueryParams = rendered.queryParams
        )

        assertEquals(Validation.valid(originalParams), parsed)
    }
}
