package io.github.bbasinsk.http.ktor3

import io.github.bbasinsk.http.AuthFailure
import io.github.bbasinsk.http.AuthHandler
import io.github.bbasinsk.http.Http
import io.github.bbasinsk.http.auth
import io.github.bbasinsk.http.header
import io.github.bbasinsk.http.optional
import io.github.bbasinsk.http.or
import io.github.bbasinsk.schema.Schema
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.server.request.ApplicationReceivePipeline
import io.ktor.server.testing.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AuthTest {
    data class User(val id: String, val name: String)
    data class Payload(val message: String)

    private val payloadSchema = Schema.record(
        Schema.field(Schema.string(), "message") { message },
        ::Payload
    )

    private val missingChallenge = """Bearer resource_metadata="https://example.com/.well-known/oauth-protected-resource""""
    private val invalidChallenge = """$missingChallenge, error="invalid_token""""

    private val mcpChallengeHandler = AuthHandler.withChallenge(
        challenge = { failure ->
            when (failure) {
                AuthFailure.Missing -> missingChallenge
                AuthFailure.Invalid -> invalidChallenge
            }
        },
    ) { token ->
        if (token == "throw-token") throw RuntimeException("JWT parse failed")
        if (token == "valid-token") User("1", "Test User") else null
    }

    private val mcpPostEndpoint = Http.post { Root / "mcp" }
        .input { json { payloadSchema } }
        .output { status(Ok) { plain { string() } } }
        .auth { bearer<User>() }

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
        assertNull(response.headers[HttpHeaders.WWWAuthenticate])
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
    fun standardHandlerCatchesValidationExceptions() = testApplication {
        val api = Http.get { Root / "profile" }
            .auth { bearer<User>() }
            .output { status(Ok) { plain { string() } } }

        val throwingHandler = AuthHandler.standard<User> { _ ->
            throw RuntimeException("JWT parsing failed")
        }

        application {
            endpoints {
                handle(api, throwingHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val response = client.get("/profile") {
            header("Authorization", "Bearer malformed-token")
        }
        assertEquals(401, response.status.value)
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
    fun withRedirectHandlerCatchesValidationExceptions() = testApplication {
        val api = Http.get { Root / "protected" }
            .auth { bearer<User>() }
            .output { status(Ok) { plain { string() } } }

        val throwingHandler = AuthHandler.withRedirect<User>("/login") { _ ->
            throw RuntimeException("JWT parsing failed")
        }

        application {
            endpoints {
                handle(api, throwingHandler) { request ->
                    success("Hello ${request.auth.name}")
                }
            }
        }

        val noRedirectClient = createClient {
            followRedirects = false
        }
        val response = noRedirectClient.get("/protected") {
            header("Authorization", "Bearer malformed-token")
        }
        assertEquals(302, response.status.value)
        assertEquals("/login", response.headers["Location"])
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
        assertNull(response.headers[HttpHeaders.WWWAuthenticate])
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

    @Test
    fun bearerChallengePostHandlesValidMissingAndInvalidCredentialsWithoutReadingDeniedBodies() = testApplication {
        var receiveAttempts = 0
        application {
            receivePipeline.intercept(ApplicationReceivePipeline.Before) {
                receiveAttempts++
            }
            endpoints {
                handle(mcpPostEndpoint, mcpChallengeHandler) { request ->
                    success("Hello ${request.auth.name}: ${request.input.message}")
                }
            }
        }

        // Missing Authorization header: empty, malformed, and valid JSON bodies all return 401 without reading body
        val missingEmpty = client.post("/mcp")
        assertEquals(401, missingEmpty.status.value)
        assertEquals(missingChallenge, missingEmpty.headers[HttpHeaders.WWWAuthenticate])

        val missingMalformed = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            setBody("{not-json")
        }
        assertEquals(401, missingMalformed.status.value)
        assertEquals(missingChallenge, missingMalformed.headers[HttpHeaders.WWWAuthenticate])

        val missingValidJson = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            setBody("""{"message":"ping"}""")
        }
        assertEquals(401, missingValidJson.status.value)
        assertEquals(missingChallenge, missingValidJson.headers[HttpHeaders.WWWAuthenticate])

        val wrongScheme = client.post("/mcp") {
            header(HttpHeaders.Authorization, "Basic dXNlcjpwYXNz")
            contentType(ContentType.Application.Json)
            setBody("{not-json")
        }
        assertEquals(401, wrongScheme.status.value)
        assertEquals(missingChallenge, wrongScheme.headers[HttpHeaders.WWWAuthenticate])

        val blankBearer = client.post("/mcp") {
            header(HttpHeaders.Authorization, "Bearer ")
        }
        assertEquals(401, blankBearer.status.value)
        assertEquals(missingChallenge, blankBearer.headers[HttpHeaders.WWWAuthenticate])

        val commaJoinedAuthorization = client.post("/mcp") {
            header(HttpHeaders.Authorization, "Bearer valid-token, Bearer other-token")
        }
        assertEquals(401, commaJoinedAuthorization.status.value)
        assertEquals(invalidChallenge, commaJoinedAuthorization.headers[HttpHeaders.WWWAuthenticate])

        // Invalid Bearer token: empty, malformed, valid JSON, and throwing validator all return 401 with invalid_token
        val invalidEmpty = client.post("/mcp") {
            header(HttpHeaders.Authorization, "Bearer invalid-token")
        }
        assertEquals(401, invalidEmpty.status.value)
        assertEquals(invalidChallenge, invalidEmpty.headers[HttpHeaders.WWWAuthenticate])

        val invalidMalformed = client.post("/mcp") {
            header(HttpHeaders.Authorization, "Bearer invalid-token")
            contentType(ContentType.Application.Json)
            setBody("{not-json")
        }
        assertEquals(401, invalidMalformed.status.value)
        assertEquals(invalidChallenge, invalidMalformed.headers[HttpHeaders.WWWAuthenticate])

        val invalidValidJson = client.post("/mcp") {
            header(HttpHeaders.Authorization, "Bearer invalid-token")
            contentType(ContentType.Application.Json)
            setBody("""{"message":"ping"}""")
        }
        assertEquals(401, invalidValidJson.status.value)
        assertEquals(invalidChallenge, invalidValidJson.headers[HttpHeaders.WWWAuthenticate])

        val throwingValidator = client.post("/mcp") {
            header(HttpHeaders.Authorization, "Bearer throw-token")
            contentType(ContentType.Application.Json)
            setBody("{not-json")
        }
        assertEquals(401, throwingValidator.status.value)
        assertEquals(invalidChallenge, throwingValidator.headers[HttpHeaders.WWWAuthenticate])

        assertEquals(0, receiveAttempts)

        // Valid Bearer token (including RFC 9110 multiple spaces) reaches body decoding and handler
        val validResponse = client.post("/mcp") {
            header(HttpHeaders.Authorization, "Bearer valid-token")
            contentType(ContentType.Application.Json)
            setBody("""{"message":"ping"}""")
        }
        assertEquals(200, validResponse.status.value)
        assertNull(validResponse.headers[HttpHeaders.WWWAuthenticate])
        assertEquals("Hello Test User: ping", validResponse.bodyAsText())
        assertEquals(1, receiveAttempts)

        val multiSpaceValidResponse = client.post("/mcp") {
            header(HttpHeaders.Authorization, "Bearer  valid-token")
            contentType(ContentType.Application.Json)
            setBody("""{"message":"pong"}""")
        }
        assertEquals(200, multiSpaceValidResponse.status.value)
        assertEquals("Hello Test User: pong", multiSpaceValidResponse.bodyAsText())
        assertEquals(2, receiveAttempts)
    }

    @Test
    fun bearerChallengeRunsBeforeRequiredParameterValidation() = testApplication {
        val api = Http.post { Root / "mcp" }
            .header { schema("Mcp-Session-Id") { string() } }
            .input { json { payloadSchema } }
            .output { status(Ok) { plain { string() } } }
            .auth { bearer<User>() }

        application {
            endpoints {
                handle(api, mcpChallengeHandler) { request ->
                    success("${request.params}:${request.input.message}")
                }
            }
        }

        val response = client.post("/mcp")
        assertEquals(401, response.status.value)
        assertEquals(missingChallenge, response.headers[HttpHeaders.WWWAuthenticate])
    }

    @Test
    fun validatorLocalTimeoutPreservesExistingStandardAndRedirectResponses() = testApplication {
        val standardApi = Http.get { Root / "standard-timeout" }
            .auth { bearer<User>() }
            .output { status(Ok) { plain { string() } } }
        val redirectApi = Http.get { Root / "redirect-timeout" }
            .auth { bearer<User>() }
            .output { status(Ok) { plain { string() } } }

        val timeoutStandard = AuthHandler.standard<User> {
            withTimeout(1) { delay(1_000); User("1", "Test User") }
        }
        val timeoutRedirect = AuthHandler.withRedirect<User>("/login") {
            withTimeout(1) { delay(1_000); User("1", "Test User") }
        }

        application {
            endpoints {
                handle(standardApi, timeoutStandard) { success(it.auth.name) }
                handle(redirectApi, timeoutRedirect) { success(it.auth.name) }
            }
        }

        val noRedirectClient = createClient { followRedirects = false }
        val standardResponse = noRedirectClient.get("/standard-timeout") {
            header(HttpHeaders.Authorization, "Bearer slow-token")
        }
        assertEquals(401, standardResponse.status.value)
        assertNull(standardResponse.headers[HttpHeaders.WWWAuthenticate])

        val redirectResponse = noRedirectClient.get("/redirect-timeout") {
            header(HttpHeaders.Authorization, "Bearer slow-token")
        }
        assertEquals(302, redirectResponse.status.value)
        assertEquals("/login", redirectResponse.headers[HttpHeaders.Location])
    }

    @Test
    fun extractAuthorizationSchemeRejectsDuplicateHeadersAndNormalizesSpaces() {
        assertNull(
            extractBearerToken(
                headersOf(HttpHeaders.Authorization, listOf("Bearer valid-token", "Bearer other-token"))
            )
        )
        assertNull(
            extractBearerToken(
                headersOf(HttpHeaders.Authorization, listOf("Bearer other-token", "Bearer valid-token"))
            )
        )
        assertNull(
            extractBasicCredentials(
                headersOf(HttpHeaders.Authorization, listOf("Basic dXNlcjpwYXNz", "Basic b3RoZXI6cGFzcw=="))
            )
        )
        assertEquals("valid-token", extractBearerToken(headersOf(HttpHeaders.Authorization, "Bearer  valid-token ")))
        assertNull(extractBearerToken(headersOf(HttpHeaders.Authorization, "Bearer   ")))
        assertEquals("dXNlcjpwYXNz", extractBasicCredentials(headersOf(HttpHeaders.Authorization, "Basic  dXNlcjpwYXNz")))
    }

    @Test
    fun authHandlerExceptionReturnsSanitized500() = testApplication {
        val brokenHandler = AuthHandler.withChallenge<User>(
            challenge = { "   " },
        ) { null }

        application {
            endpoints {
                handle(mcpPostEndpoint, brokenHandler) { success(it.input.message) }
            }
        }

        val response = client.post("/mcp")
        assertEquals(500, response.status.value)
        assertEquals("Internal Server Error", response.bodyAsText())
        assertNull(response.headers[HttpHeaders.WWWAuthenticate])
    }

    @Test
    fun optionalAuthWithChallengeHandlerDoesNotSendWwwAuthenticateHeader() = testApplication {
        val api = Http.get { Root / "feed" }
            .auth { bearer<User>().optional() }
            .output { status(Ok) { plain { string() } } }

        val challengeHandler = AuthHandler.withChallenge(
            challenge = { """Bearer realm="feed"""" },
        ) { token ->
            if (token == "valid-token") User("1", "Test User") else null
        }

        application {
            endpoints {
                handle(api, challengeHandler) { request ->
                    success("Hello ${request.auth?.name ?: "Anonymous"}")
                }
            }
        }

        val response = client.get("/feed") {
            header(HttpHeaders.Authorization, "Bearer invalid-token")
        }
        assertEquals(200, response.status.value)
        assertNull(response.headers[HttpHeaders.WWWAuthenticate])
        assertEquals("Hello Anonymous", response.bodyAsText())
    }

}
