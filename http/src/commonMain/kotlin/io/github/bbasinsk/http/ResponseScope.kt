package io.github.bbasinsk.http

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * The receiver of every endpoint handler. Its functions take the endpoint's own [Error] and
 * [Output] types, so a value of the wrong type fails to compile at the argument, with both
 * types in the message:
 *
 * ```
 * Argument type mismatch: actual type is 'String', but 'Person' was expected.
 * ```
 */
class ResponseScope<Error, Output> internal constructor() {
    fun success(value: Output): Response<Error, Output> = Response.CompletionSuccess(value)

    fun error(value: Error): Response<Error, Output> = Response.CompletionError(value)

    /**
     * Success for an endpoint whose output is `empty()`.
     */
    fun ResponseScope<Error, Nothing?>.success(): Response<Error, Nothing?> = Response.CompletionSuccess(null)

    /**
     * Error for an endpoint whose error is `empty()`.
     */
    fun ResponseScope<Nothing?, Output>.error(): Response<Nothing?, Output> = Response.CompletionError(null)

    /**
     * Without this overload, `error(value)` with a value that is not the endpoint's error type
     * resolves to the standard library's `error(message)`. That compiles and throws at runtime.
     *
     * It is generic because Kotlin prefers a non-generic overload when both match equally well. So
     * when the endpoint's error type is `Any?`, `error(value)` still resolves to the typed overload
     * instead of being ambiguous.
     */
    @Deprecated(
        "error(value) takes the type declared in this endpoint's .error { }. To throw an exception, call kotlin.error(message).",
        level = DeprecationLevel.ERROR,
    )
    fun <T> error(value: T): Nothing = kotlin.error(value.toString())

    /**
     * Creates a streaming success response from a flow of SSE events.
     */
    fun streamingSuccess(events: Flow<SSEEvent<Output>>): Response<Error, Output> = Response.StreamingSuccess(events)

    /**
     * Creates a streaming error response from a flow of SSE events.
     */
    fun streamingError(events: Flow<SSEEvent<Error>>): Response<Error, Output> = Response.StreamingError(events)

    /**
     * Creates a streaming success response from a flow of data values.
     * Automatically wraps each value in an SSEEvent.
     */
    fun streamingSuccessData(data: Flow<Output>): Response<Error, Output> =
        Response.StreamingSuccess(data.map { SSEEvent.data(it) })

    /**
     * Creates a streaming error response from a flow of error values.
     * Automatically wraps each value in an SSEEvent.
     */
    fun streamingErrorData(errors: Flow<Error>): Response<Error, Output> =
        Response.StreamingError(errors.map { SSEEvent.data(it) })
}
