package io.github.bbasinsk.http

sealed interface HttpResult<out E, out A> {
    data class Success<A>(val value: A) : HttpResult<Nothing, A>
    data class Failure<E>(val status: Int, val error: E) : HttpResult<E, Nothing>
    data class Unexpected(val failure: CallFailure) : HttpResult<Nothing, Nothing>
}

sealed class CallFailure(message: String, cause: Throwable?) : Exception(message, cause) {
    class NoResponse(override val cause: Throwable) :
        CallFailure("No response: ${cause.message ?: cause::class.simpleName}", cause)

    class UnexpectedStatus(val status: Int, val body: String) :
        CallFailure("Unexpected status $status: $body", null)

    class UnreadableResponse(val status: Int, override val cause: Throwable) :
        CallFailure("Unreadable $status response: ${cause.message}", cause)
}
