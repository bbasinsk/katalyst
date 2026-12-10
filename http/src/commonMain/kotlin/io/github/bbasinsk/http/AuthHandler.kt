package io.github.bbasinsk.http

sealed interface AuthResult<out A> {
    data class Success<A>(val principal: A) : AuthResult<A>
    data object Unauthorized : AuthResult<Nothing>

    /** Responds `401 Unauthorized` with [wwwAuthenticate] as the `WWW-Authenticate` header (RFC 9110 §11.6.1). */
    data class Challenge(val wwwAuthenticate: String) : AuthResult<Nothing> {
        init {
            require(wwwAuthenticate.isNotBlank()) { "A 401 challenge must name at least one auth scheme" }
            require(wwwAuthenticate.none { it.isISOControl() }) { "A 401 challenge must not contain control characters" }
        }
    }
    data class Redirect(val location: String) : AuthResult<Nothing> {
        companion object {
            operator fun <P> invoke(endpoint: Http<P, *, *, *, *>, params: P): Redirect =
                Redirect(endpoint.params.render(params).toUrlPath())
        }
    }
}

/**
 * Turns a request's credential into an [AuthResult]. A `validate` function returns null to reject the credential.
 * An exception it throws, such as a token service outage or a timeout, is not a rejection: it propagates, and the
 * server adapter answers `500` instead of telling the client its credential is bad. A request the client cancelled
 * gets no response.
 */
fun interface AuthHandler<A> {
    suspend fun handle(token: String?): AuthResult<A>

    companion object {
        private suspend fun <A> validateToken(
            token: String?,
            validate: suspend (String) -> A?,
            onMissing: AuthResult<Nothing>,
            onRejected: AuthResult<Nothing>,
        ): AuthResult<A> {
            if (token == null) return onMissing
            val principal = validate(token) ?: return onRejected
            return AuthResult.Success(principal)
        }

        fun <A> standard(validate: suspend (String) -> A?): AuthHandler<A> =
            AuthHandler { token -> validateToken(token, validate, AuthResult.Unauthorized, AuthResult.Unauthorized) }

        /**
         * Responds `401 Unauthorized` with a `WWW-Authenticate` header: [missing] when the request carries no
         * credential, [rejected] when validation returns null. RFC 6750 §3.1 says [missing] should
         * carry no error code, and [rejected] should carry `error="invalid_token"`.
         */
        fun <A> withChallenge(missing: String, rejected: String, validate: suspend (String) -> A?): AuthHandler<A> {
            val onMissing = AuthResult.Challenge(missing)
            val onRejected = AuthResult.Challenge(rejected)
            return AuthHandler { token -> validateToken(token, validate, onMissing, onRejected) }
        }

        fun <A> withRedirect(location: String, validate: suspend (String) -> A?): AuthHandler<A> {
            val redirect = AuthResult.Redirect(location)
            return AuthHandler { token -> validateToken(token, validate, redirect, redirect) }
        }

        fun <A, P> withRedirect(endpoint: Http<P, *, *, *, *>, params: P, validate: suspend (String) -> A?): AuthHandler<A> {
            val redirect = AuthResult.Redirect(endpoint, params)
            return AuthHandler { token -> validateToken(token, validate, redirect, redirect) }
        }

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
        is AuthResult.Unauthorized, is AuthResult.Challenge, is AuthResult.Redirect -> AuthResult.Success(null)
    }
}
