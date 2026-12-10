package io.github.bbasinsk.http.ktor3

import io.github.bbasinsk.http.AuthHandler
import io.github.bbasinsk.http.Http
import io.github.bbasinsk.http.auth
import io.github.bbasinsk.http.optional
import io.github.bbasinsk.http.or
import io.github.bbasinsk.schema.Schema
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class AuthTest {
    data class User(val id: String, val name: String)

    private val userHandler = AuthHandler.standard<User> { token ->
        if (token == "valid-token") User("1", "Test User") else null
    }

    private val basicHandler = AuthHandler.standard<User> { base64Credentials ->
        if (base64Credentials == "dXNlcjpwYXNz") User("1", "Basic User") else null
    }

    private val apiKeyHandler = AuthHandler.standard<User> { key ->
        if (key == "secret-api-key") User("1", "API User") else null
    }

    private val cookieHandler = AuthHandler.standard<User> { cookieValue ->
        if (cookieValue == "valid-session") User("1", "Cookie User") else null
    }

    @Test
    fun bearerAuthSuccess() = testApplication {
        val api = Http.get { Root / "profile" }
            .auth { bearer<User>() }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, userHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/profile") {
            header("Authorization", "Bearer valid-token")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Test User", response.bodyAsText())
    }

    @Test
    fun bearerAuthMissingReturns401() = testApplication {
        val api = Http.get { Root / "profile" }
            .auth { bearer<User>() }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, userHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/profile")
        assertEquals(401, response.status.value)
    }

    @Test
    fun basicAuthSuccess() = testApplication {
        val api = Http.get { Root / "admin" }
            .auth { basic<User>() }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, basicHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/admin") {
            header("Authorization", "Basic dXNlcjpwYXNz")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Basic User", response.bodyAsText())
    }

    @Test
    fun apiKeyHeaderAuthSuccess() = testApplication {
        val api = Http.get { Root / "data" }
            .auth { apiKeyHeader<User>("X-API-Key") }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, apiKeyHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/data") {
            header("X-API-Key", "secret-api-key")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello API User", response.bodyAsText())
    }

    @Test
    fun apiKeyHeaderMissingReturns401() = testApplication {
        val api = Http.get { Root / "data" }
            .auth { apiKeyHeader<User>("X-API-Key") }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, apiKeyHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/data")
        assertEquals(401, response.status.value)
    }

    @Test
    fun cookieAuthSuccess() = testApplication {
        val api = Http.get { Root / "dashboard" }
            .auth { cookie<User>("session") }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, cookieHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/dashboard") {
            cookie("session", "valid-session")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Cookie User", response.bodyAsText())
    }

    @Test
    fun cookieAuthMissingReturns401() = testApplication {
        val api = Http.get { Root / "dashboard" }
            .auth { cookie<User>("session") }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, cookieHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/dashboard")
        assertEquals(401, response.status.value)
    }

    @Test
    fun cookieAuthInvalidReturns401() = testApplication {
        val api = Http.get { Root / "dashboard" }
            .auth { cookie<User>("session") }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, cookieHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/dashboard") {
            cookie("session", "invalid-session")
        }
        assertEquals(401, response.status.value)
    }

    @Test
    fun optionalCookieAuthWithValidCookie() = testApplication {
        val api = Http.get { Root / "content" }
            .auth { cookie<User>("session").optional() }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, cookieHandler) { request ->
                    val greeting = request.auth?.name ?: "Anonymous"
                    success("Hello $greeting")
                }
            }
        }

        val response = client.get("/content") {
            cookie("session", "valid-session")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Cookie User", response.bodyAsText())
    }

    @Test
    fun optionalCookieAuthWithoutCookieReturnsNull() = testApplication {
        val api = Http.get { Root / "content" }
            .auth { cookie<User>("session").optional() }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, cookieHandler) { request ->
                    val greeting = request.auth?.name ?: "Anonymous"
                    success("Hello $greeting")
                }
            }
        }

        val response = client.get("/content")
        assertEquals(200, response.status.value)
        assertEquals("Hello Anonymous", response.bodyAsText())
    }

    @Test
    fun optionalAuthWithValidToken() = testApplication {
        val api = Http.get { Root / "feed" }
            .auth { bearer<User>().optional() }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, userHandler) { request ->
                    val greeting = request.auth?.name ?: "Anonymous"
                    success("Hello $greeting")
                }
            }
        }

        val response = client.get("/feed") {
            header("Authorization", "Bearer valid-token")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Test User", response.bodyAsText())
    }

    @Test
    fun optionalAuthWithoutTokenReturnsNull() = testApplication {
        val api = Http.get { Root / "feed" }
            .auth { bearer<User>().optional() }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, userHandler) { request ->
                    val greeting = request.auth?.name ?: "Anonymous"
                    success("Hello $greeting")
                }
            }
        }

        val response = client.get("/feed")
        assertEquals(200, response.status.value)
        assertEquals("Hello Anonymous", response.bodyAsText())
    }

    @Test
    fun optionalAuthWithInvalidTokenReturnsNull() = testApplication {
        val api = Http.get { Root / "feed" }
            .auth { bearer<User>().optional() }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, userHandler) { request ->
                    val greeting = request.auth?.name ?: "Anonymous"
                    success("Hello $greeting")
                }
            }
        }

        val response = client.get("/feed") {
            header("Authorization", "Bearer invalid-token")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Anonymous", response.bodyAsText())
    }

    @Test
    fun authWithRedirectOnFailure() = testApplication {
        val api = Http.get { Root / "protected" }
            .auth { bearer<User>() }
            .output { status(Ok) { plain { string() } } }

        val redirectHandler = AuthHandler.withRedirect<User>("/login") { token ->
            if (token == "valid-token") User("1", "Test User") else null
        }

        application {
            endpoints {
                handle(api, redirectHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val noRedirectClient = createClient {
            followRedirects = false
        }
        val response = noRedirectClient.get("/protected")
        assertEquals(302, response.status.value)
        assertEquals("/login", response.headers["Location"])
    }

    @Test
    fun authWithStaticHandler() = testApplication {
        val api = Http.get { Root / "dev" }
            .auth { bearer<User>() }
            .output { status(Ok) { plain { string() } } }

        val devHandler = AuthHandler.static(User("dev", "Dev User"))

        application {
            endpoints {
                handle(api, devHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/dev")
        assertEquals(200, response.status.value)
        assertEquals("Hello Dev User", response.bodyAsText())
    }

    @Test
    fun staticIgnoresProvidedToken() = testApplication {
        val api = Http.get { Root / "dev" }
            .auth { bearer<User>() }
            .output { status(Ok) { plain { string() } } }

        val devHandler = AuthHandler.static(User("dev", "Dev User"))

        application {
            endpoints {
                handle(api, devHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/dev") {
            header("Authorization", "Bearer any-token-is-ignored")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Dev User", response.bodyAsText())
    }

    @Test
    fun withRedirectInvalidTokenReturnsRedirect() = testApplication {
        val api = Http.get { Root / "protected" }
            .auth { bearer<User>() }
            .output { status(Ok) { plain { string() } } }

        val redirectHandler = AuthHandler.withRedirect<User>("/login") { token ->
            if (token == "valid-token") User("1", "Test User") else null
        }

        application {
            endpoints {
                handle(api, redirectHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val noRedirectClient = createClient {
            followRedirects = false
        }
        val response = noRedirectClient.get("/protected") {
            header("Authorization", "Bearer invalid-token")
        }
        assertEquals(302, response.status.value)
        assertEquals("/login", response.headers["Location"])
    }

    @Test
    fun withRedirectValidTokenReturnsSuccess() = testApplication {
        val api = Http.get { Root / "protected" }
            .auth { bearer<User>() }
            .output { status(Ok) { plain { string() } } }

        val redirectHandler = AuthHandler.withRedirect<User>("/login") { token ->
            if (token == "valid-token") User("1", "Test User") else null
        }

        application {
            endpoints {
                handle(api, redirectHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/protected") {
            header("Authorization", "Bearer valid-token")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Test User", response.bodyAsText())
    }

    @Test
    fun optionalAuthWithRedirectHandlerAndInvalidTokenReturnsNull() = testApplication {
        val api = Http.get { Root / "feed" }
            .auth { bearer<User>().optional() }
            .output { status(Ok) { plain { string() } } }

        val redirectHandler = AuthHandler.withRedirect<User>("/login") { token ->
            if (token == "valid-token") User("1", "Test User") else null
        }

        application {
            endpoints {
                handle(api, redirectHandler) { request ->
                    val greeting = request.auth?.name ?: "Anonymous"
                    success("Hello $greeting")
                }
            }
        }

        val response = client.get("/feed") {
            header("Authorization", "Bearer invalid-token")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Anonymous", response.bodyAsText())
    }

    @Test
    fun oneOfBearerOrCookieWithBearerToken() = testApplication {
        val api = Http.get { Root / "profile" }
            .auth { bearer<User>() or cookie("session") }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, userHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/profile") {
            header("Authorization", "Bearer valid-token")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Test User", response.bodyAsText())
    }

    @Test
    fun oneOfBearerOrCookieWithCookie() = testApplication {
        val api = Http.get { Root / "profile" }
            .auth { bearer<User>() or cookie("session") }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, userHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/profile") {
            cookie("session", "valid-token")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Test User", response.bodyAsText())
    }

    @Test
    fun oneOfBearerOrCookieWithNeitherReturns401() = testApplication {
        val api = Http.get { Root / "profile" }
            .auth { bearer<User>() or cookie("session") }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, userHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/profile")
        assertEquals(401, response.status.value)
    }

    @Test
    fun oneOfBearerOrCookiePrefersFirstScheme() = testApplication {
        val api = Http.get { Root / "profile" }
            .auth { bearer<User>() or cookie("session") }
            .output { status(Ok) { plain { string() } } }

        val multiTokenHandler = AuthHandler.standard<User> { token ->
            if (token == "bearer-token") User("1", "Bearer User")
            else if (token == "cookie-token") User("2", "Cookie User")
            else null
        }

        application {
            endpoints {
                handle(api, multiTokenHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/profile") {
            header("Authorization", "Bearer bearer-token")
            cookie("session", "cookie-token")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Bearer User", response.bodyAsText())
    }

    @Test
    fun oneOfOptionalWithBearerOrCookieWithoutEither() = testApplication {
        val api = Http.get { Root / "feed" }
            .auth { (bearer<User>() or cookie("session")).optional() }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, userHandler) { request ->
                    val greeting = request.auth?.name ?: "Anonymous"
                    success("Hello $greeting")
                }
            }
        }

        val response = client.get("/feed")
        assertEquals(200, response.status.value)
        assertEquals("Hello Anonymous", response.bodyAsText())
    }

    @Test
    fun oneOfBearerOrCookieWithInvalidBearerAndValidCookie() = testApplication {
        val api = Http.get { Root / "profile" }
            .auth { bearer<User>() or cookie("session") }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, userHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/profile") {
            header("Authorization", "Bearer invalid-token")
            cookie("session", "valid-token")
        }
        assertEquals(401, response.status.value)
    }

    data class Message(val method: String)

    private val messageSchema = Schema.record(
        Schema.field(Schema.string(), "method") { method },
        ::Message
    )

    private val missingTokenChallenge =
        """Bearer resource_metadata="https://example.test/.well-known/oauth-protected-resource""""
    private val invalidTokenChallenge =
        """Bearer error="invalid_token", resource_metadata="https://example.test/.well-known/oauth-protected-resource""""

    private val challengeHandler = AuthHandler.withChallenge<User>(
        missing = missingTokenChallenge,
        rejected = invalidTokenChallenge,
    ) { token ->
        if (token == "valid-token") User("1", "Test User") else null
    }

    private fun ApplicationTestBuilder.challengeEndpoint() {
        val api = Http.post { Root / "mcp" }
            .auth { bearer<User>() }
            .input { json { messageSchema } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, challengeHandler) { request ->
                    success("${request.auth.name} called ${request.input.method}")
                }
            }
        }
    }

    @Test
    fun challengeAuthWithValidTokenRunsHandler() = testApplication {
        challengeEndpoint()

        val response = client.post("/mcp") {
            header(HttpHeaders.Authorization, "Bearer valid-token")
            contentType(ContentType.Application.Json)
            setBody("""{"method":"tools/list"}""")
        }
        assertEquals(200, response.status.value)
        assertEquals("Test User called tools/list", response.bodyAsText())
        assertNull(response.headers[HttpHeaders.WWWAuthenticate])
    }

    @Test
    fun challengeAuthWithoutTokenReturns401WithChallengeBeforeReadingBody() = testApplication {
        challengeEndpoint()

        for (body in listOf("", "not json")) {
            val response = client.post("/mcp") {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            assertEquals(401, response.status.value)
            assertEquals(missingTokenChallenge, response.headers[HttpHeaders.WWWAuthenticate])
        }
    }

    @Test
    fun challengeAuthWithInvalidTokenReturns401WithInvalidTokenError() = testApplication {
        challengeEndpoint()

        for (body in listOf("", "not json")) {
            val response = client.post("/mcp") {
                header(HttpHeaders.Authorization, "Bearer wrong-token")
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            assertEquals(401, response.status.value)
            assertEquals(invalidTokenChallenge, response.headers[HttpHeaders.WWWAuthenticate])
        }
    }

    private fun ApplicationTestBuilder.throwingAuthEndpoint(handler: AuthHandler<User>) {
        val api = Http.get { Root / "profile" }
            .auth { bearer<User>() }
            .output { status(Ok) { plain { string() } } }
        application { endpoints { handle(api, handler) { request -> success("Hello ${request.auth.name}") } } }
    }

    private suspend fun ApplicationTestBuilder.getProfileWithToken(): HttpResponse =
        createClient { followRedirects = false }.get("/profile") {
            header(HttpHeaders.Authorization, "Bearer some-token")
        }

    @Test
    fun challengeHandlerWhoseCheckThrowsReturns500WithoutChallenge() = testApplication {
        throwingAuthEndpoint(
            AuthHandler.withChallenge(missingTokenChallenge, invalidTokenChallenge) { _ ->
                throw IllegalStateException("token service unavailable")
            }
        )

        val response = getProfileWithToken()
        assertEquals(500, response.status.value)
        assertNull(response.headers[HttpHeaders.WWWAuthenticate])
    }

    @Test
    fun standardHandlerWhoseCheckThrowsReturns500() = testApplication {
        throwingAuthEndpoint(AuthHandler.standard { _ -> throw IllegalStateException("token service unavailable") })

        assertEquals(500, getProfileWithToken().status.value)
    }

    @Test
    fun redirectHandlerWhoseCheckThrowsReturns500WithoutRedirect() = testApplication {
        throwingAuthEndpoint(AuthHandler.withRedirect("/login") { _ -> throw IllegalStateException("token service unavailable") })

        val response = getProfileWithToken()
        assertEquals(500, response.status.value)
        assertNull(response.headers[HttpHeaders.Location])
    }

    @Test
    fun handlerWhoseCheckThrowsAnErrorReturns500() = testApplication {
        throwingAuthEndpoint(AuthHandler.standard { _ -> TODO("token check") })

        assertEquals(500, getProfileWithToken().status.value)
    }

    @Test
    fun optionalAuthWhoseCheckThrowsReturns500() = testApplication {
        val api = Http.get { Root / "profile" }
            .auth { bearer<User>().optional() }
            .output { status(Ok) { plain { string() } } }
        val throwingHandler = AuthHandler.standard<User> { _ -> throw IllegalStateException("token service unavailable") }
        application { endpoints { handle(api, throwingHandler) { request -> success("Hello ${request.auth?.name ?: "Anonymous"}") } } }

        assertEquals(500, getProfileWithToken().status.value)
    }

    @Test
    fun handlerWhoseCheckTimesOutReturns500() = testApplication {
        throwingAuthEndpoint(AuthHandler.withChallenge(missingTokenChallenge, invalidTokenChallenge) { _ ->
            withTimeout(1.milliseconds) { awaitCancellation() }
        })

        val response = getProfileWithToken()
        assertEquals(500, response.status.value)
        assertNull(response.headers[HttpHeaders.WWWAuthenticate])
    }

    @Test
    fun wrongContentTypeOnAuthenticatedEndpointStillReturns415() = testApplication {
        val api = Http.post { Root / "upload" }
            .auth { bearer<User>() }
            .input { multipart { multipartInput() } }
            .output { status(Ok) { plain { string() } } }
        application { endpoints { handle(api, userHandler) { _ -> success("uploaded") } } }

        val response = client.post("/upload") {
            header(HttpHeaders.Authorization, "Bearer valid-token")
            contentType(ContentType.Application.Json)
            setBody("{}")
        }
        assertEquals(415, response.status.value)
    }

    @Test
    fun optionalChallengeAuthWithInvalidTokenReturnsNullWithoutChallenge() = testApplication {
        val api = Http.get { Root / "feed" }
            .auth { bearer<User>().optional() }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, challengeHandler) { request ->
                    success("Hello ${request.auth?.name ?: "Anonymous"}")
                }
            }
        }

        val response = client.get("/feed") {
            header(HttpHeaders.Authorization, "Bearer wrong-token")
        }
        assertEquals(200, response.status.value)
        assertEquals("Hello Anonymous", response.bodyAsText())
        assertNull(response.headers[HttpHeaders.WWWAuthenticate])
    }

    @Test
    fun standardAuthWithoutTokenReturns401BeforeReadingBody() = testApplication {
        val api = Http.post { Root / "messages" }
            .auth { bearer<User>() }
            .input { json { messageSchema } }
            .output { status(Ok) { plain { string() } } }

        application {
            endpoints {
                handle(api, userHandler) { request -> success(request.input.method) }
            }
        }

        val response = client.post("/messages") {
            contentType(ContentType.Application.Json)
            setBody("not json")
        }
        assertEquals(401, response.status.value)
        assertNull(response.headers[HttpHeaders.WWWAuthenticate])
    }

    @Test
    fun challengeHandlerRejectsBlankChallengeAtConstruction() {
        assertFailsWith<IllegalArgumentException> {
            AuthHandler.withChallenge<User>(missing = " ", rejected = invalidTokenChallenge) { null }
        }
    }

    @Test
    fun challengeHandlerRejectsControlCharactersAtConstruction() {
        assertFailsWith<IllegalArgumentException> {
            AuthHandler.withChallenge<User>(
                missing = missingTokenChallenge,
                rejected = "Bearer error=\"invalid_token\"\r\nSet-Cookie: x=y",
            ) { null }
        }
    }
}
