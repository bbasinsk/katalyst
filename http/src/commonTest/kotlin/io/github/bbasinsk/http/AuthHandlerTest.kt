package io.github.bbasinsk.http

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AuthHandlerTest {
    private val resourceMetadataUrl = "https://example.com/.well-known/oauth-protected-resource"
    private val missingChallenge = """Bearer resource_metadata="$resourceMetadataUrl""""
    private val invalidChallenge = """Bearer resource_metadata="$resourceMetadataUrl", error="invalid_token""""

    private fun bearerChallenge(failure: AuthFailure): String = when (failure) {
        AuthFailure.Missing -> missingChallenge
        AuthFailure.Invalid -> invalidChallenge
    }

    @Test
    fun withChallengeReturnsSuccessForValidToken() = runTest {
        val handler = AuthHandler.withChallenge(::bearerChallenge) { token ->
            if (token == "valid") "alice" else null
        }

        assertEquals(AuthResult.Success("alice"), handler.handle("valid"))
    }

    @Test
    fun withChallengeDistinguishesMissingFromInvalidToken() = runTest {
        var validateCalled = false
        val handler = AuthHandler.withChallenge(::bearerChallenge) { token ->
            validateCalled = true
            if (token == "valid") "alice" else null
        }

        assertEquals(AuthResult.Unauthorized(missingChallenge), handler.handle(null))
        assertFalse(validateCalled)

        assertEquals(AuthResult.Unauthorized(invalidChallenge), handler.handle("wrong"))
    }

    @Test
    fun withChallengeTreatsValidatorExceptionAsInvalid() = runTest {
        val handler = AuthHandler.withChallenge<String>(::bearerChallenge) {
            throw IllegalStateException("malformed jwt")
        }

        assertEquals(AuthResult.Unauthorized(invalidChallenge), handler.handle("bad"))
    }

    @Test
    fun validatorLocalTimeoutTreatsCredentialAsInvalidWhileParentIsActive() = runTest {
        val standard = AuthHandler.standard<String> {
            withTimeout(1) { delay(1_000); "alice" }
        }
        val redirect = AuthHandler.withRedirect<String>("/login") {
            withTimeout(1) { delay(1_000); "alice" }
        }
        val challenged = AuthHandler.withChallenge<String>(::bearerChallenge) {
            withTimeout(1) { delay(1_000); "alice" }
        }

        assertEquals(AuthResult.Unauthorized(null), standard.handle("token"))
        assertEquals(AuthResult.Redirect("/login"), redirect.handle("token"))
        assertEquals(AuthResult.Unauthorized(invalidChallenge), challenged.handle("token"))
    }

    @Test
    fun validateTokenRethrowsCancellationWhenParentCoroutineIsCancelled() = runTest {
        var returnedResult = false
        val handler = AuthHandler.withChallenge<String>(::bearerChallenge) {
            delay(1_000)
            "alice"
        }

        val job = launch {
            handler.handle("token")
            returnedResult = true
        }
        testScheduler.runCurrent()
        job.cancel(CancellationException("request cancelled"))
        job.join()

        assertTrue(job.isCancelled)
        assertFalse(returnedResult)
    }

    @Test
    fun standardLeavesWwwAuthenticateNull() = runTest {
        val handler = AuthHandler.standard<String> { null }

        assertEquals(AuthResult.Unauthorized(null), handler.handle(null))
        assertEquals(AuthResult.Unauthorized(null), handler.handle("wrong"))
    }

    @Test
    fun optionalTurnsChallengedUnauthorizedIntoNullPrincipal() = runTest {
        val handler = AuthHandler.withChallenge(::bearerChallenge) { token ->
            if (token == "valid") "alice" else null
        }.optional()

        assertEquals(AuthResult.Success(null), handler.handle(null))
        assertEquals(AuthResult.Success(null), handler.handle("wrong"))
        assertEquals(AuthResult.Success("alice"), handler.handle("valid"))
    }

    @Test
    fun unauthorizedRejectsInvalidWwwAuthenticateValues() {
        assertFailsWith<IllegalArgumentException> { AuthResult.Unauthorized("") }
        assertFailsWith<IllegalArgumentException> { AuthResult.Unauthorized("   ") }
        assertFailsWith<IllegalArgumentException> { AuthResult.Unauthorized(" Bearer realm=\"api\"") }
        assertFailsWith<IllegalArgumentException> { AuthResult.Unauthorized("Bearer realm=\"api\" ") }
        assertFailsWith<IllegalArgumentException> { AuthResult.Unauthorized("Bearer realm=\"api\"\r\nX-Evil: 1") }
        assertFailsWith<IllegalArgumentException> { AuthResult.Unauthorized("Bearer realm=\"api\"\nX-Evil: 1") }
        assertFailsWith<IllegalArgumentException> { AuthResult.Unauthorized("Bearer realm=\"api\"\u0000") }
        assertFailsWith<IllegalArgumentException> { AuthResult.Unauthorized("Bearer\trealm=\"api\"") }
        assertFailsWith<IllegalArgumentException> { AuthResult.Unauthorized("Bearer realm=\"api\"\u007F") }
        assertFailsWith<IllegalArgumentException> { AuthResult.Unauthorized("Bearer realm=\"café\"") }
    }
}
