package io.github.bbasinsk.http

import kotlinx.coroutines.flow.Flow

/**
 * What an endpoint handler returns. Build one with the [ResponseScope] functions
 * that every handler receives, such as `success(value)` and `error(value)`.
 */
sealed interface Response<Error, Output> {
    data class CompletionError<E, A>(val value: E) : Response<E, A>
    data class CompletionSuccess<E, A>(val value: A) : Response<E, A>

    /**
     * A streaming error response using Server-Sent Events.
     */
    data class StreamingError<E, A>(val events: Flow<SSEEvent<E>>) : Response<E, A>

    /**
     * A streaming success response using Server-Sent Events.
     */
    data class StreamingSuccess<E, A>(val events: Flow<SSEEvent<A>>) : Response<E, A>
}
