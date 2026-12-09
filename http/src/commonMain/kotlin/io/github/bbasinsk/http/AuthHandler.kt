package io.github.bbasinsk.http

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

enum class AuthFailure {
    Missing,
    Invalid,
}

sealed interface AuthResult<out A> {
    data class Success<A>(val principal: A) : AuthResult<A>
    data class Unauthorized(val wwwAuthenticate: String? = null) : AuthResult<Nothing> {
        init {
            require(
                wwwAuthenticate == null || (
                    wwwAuthenticate.isNotEmpty() &&
                        wwwAuthenticate.trim() == wwwAuthenticate &&
                        wwwAuthenticate.all { it in '\u0020'..'\u007E' }
                    )
            ) {
                "WWW-Authenticate header value must be non-blank printable US-ASCII without leading or trailing whitespace"
            }
        }
    }
    data class Redirect(val location: String) : AuthResult<Nothing> {
        companion object {
            operator fun <P> invoke(endpoint: Http<P, *, *, *, *>, params: P): Redirect =
                Redirect(endpoint.params.render(params).toUrlPath())
        }
    }
}

fun interface AuthHandler<A> {
    suspend fun handle(token: String?): AuthResult<A>

    companion object {
        private suspend fun <A> validateToken(
            token: String?,
            validate: suspend (String) -> A?,
            onFailure: (AuthFailure) -> AuthResult<Nothing>
        ): AuthResult<A> {
            if (token == null) return onFailure(AuthFailure.Missing)
            val principal = try {
                validate(token)
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
                null
            } catch (_: Exception) {
                null
            }
            return when (principal) {
                null -> onFailure(AuthFailure.Invalid)
                else -> AuthResult.Success(principal)
            }
        }

        fun <A> standard(validate: suspend (String) -> A?): AuthHandler<A> =
            AuthHandler { token -> validateToken(token, validate) { AuthResult.Unauthorized() } }

        fun <A> withChallenge(
            challenge: (AuthFailure) -> String,
            validate: suspend (String) -> A?
        ): AuthHandler<A> =
            AuthHandler { token -> validateToken(token, validate) { AuthResult.Unauthorized(challenge(it)) } }

        fun <A> withRedirect(location: String, validate: suspend (String) -> A?): AuthHandler<A> =
            AuthHandler { token -> validateToken(token, validate) { AuthResult.Redirect(location) } }

        fun <A, P> withRedirect(endpoint: Http<P, *, *, *, *>, params: P, validate: suspend (String) -> A?): AuthHandler<A> =
            AuthHandler { token -> validateToken(token, validate) { AuthResult.Redirect(endpoint, params) } }

        /**
         * Creates an AuthHandler that always succeeds with the given principal, ignoring any provided token.
         * WARNING: This bypasses authentication entirely. Only use for local development or testing.
         */
        fun <A> static(principal: A): AuthHandler<A> = AuthHandler { AuthResult.Success(principal) }
    }
}

fun <Auth> AuthHandler<Auth>.optional(): AuthHandler<Auth?> = AuthHandler { token ->
    when (val result = this@optional.handle(token)) {
        is AuthResult.Success -> AuthResult.Success(result.principal)
        is AuthResult.Unauthorized, is AuthResult.Redirect -> AuthResult.Success(null)
    }
}
