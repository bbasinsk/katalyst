package io.github.bbasinsk.http.ktor3

import io.github.bbasinsk.http.AuthHandler
import io.github.bbasinsk.http.Http
import io.github.bbasinsk.http.HttpEndpoint
import io.github.bbasinsk.http.Request
import io.github.bbasinsk.http.Response
import io.github.bbasinsk.http.ResponseScope
import io.github.bbasinsk.http.optional
import io.github.bbasinsk.schema.optional
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.RoutingRoot
import io.ktor.utils.io.KtorDsl

@Deprecated("Use HttpEndpointGroup instead")
fun HttpEndpoints.httpEndpoints(vararg tags: String, builder: HttpEndpoints.() -> Unit) =
    copy(tags = this.tags + tags.toList()).apply(builder)

data class HttpEndpoints(
    val underlying: MutableList<HttpEndpoint<*, *, *, *, *, RoutingCall>> = mutableListOf(),
    val tags: List<String> = emptyList(),
) {

    // Handle for endpoints with Auth = Unit (no auth required)
    @KtorDsl
    fun <Path, Input, Error, Output> handle(
        api: Http<Path, Input, Error, Output, Unit>,
        handler: suspend ResponseScope<Error, Output>.(request: Request<Path, Input, Unit, RoutingCall>) -> Response<Error, Output>
    ): HttpEndpoint<Path, Input, Error, Output, Unit, RoutingCall> =
        HttpEndpoint(
            api = api.tag(*tags.toTypedArray()),
            authHandler = null,
            handle = handler
        ).also {
            underlying.add(it)
        }

    // Handle for endpoints with auth required - authHandler must be provided
    @KtorDsl
    @JvmName("handleRequiredAuth")
    fun <Path, Input, Error, Output, Auth> handle(
        api: Http<Path, Input, Error, Output, Auth>,
        authHandler: AuthHandler<Auth>,
        handler: suspend ResponseScope<Error, Output>.(request: Request<Path, Input, Auth, RoutingCall>) -> Response<Error, Output>
    ): HttpEndpoint<Path, Input, Error, Output, Auth, RoutingCall> =
        HttpEndpoint(
            api = api.tag(*tags.toTypedArray()),
            authHandler = authHandler,
            handle = handler
        ).also {
            underlying.add(it)
        }

    // Handle for endpoints with auth optional - authHandler must be provided
    @KtorDsl
    @JvmName("handleOptionalAuth")
    fun <Path, Input, Error, Output, Auth> handle(
        api: Http<Path, Input, Error, Output, Auth?>,
        authHandler: AuthHandler<Auth>,
        handler: suspend ResponseScope<Error, Output>.(request: Request<Path, Input, Auth?, RoutingCall>) -> Response<Error, Output>
    ): HttpEndpoint<Path, Input, Error, Output, Auth?, RoutingCall> =
        HttpEndpoint(
            api = api.tag(*tags.toTypedArray()),
            authHandler = authHandler.optional(),
            handle = handler
        ).also {
            underlying.add(it)
        }

    internal fun configure(): RoutingRoot.() -> Unit = {
        underlying.forEach { httpEndpointToRoute(it) }
    }

    /**
     * Returns every [Http] definition registered in this block at the time of the call.
     *
     * By the time a handler lambda runs, the enclosing `endpoints { }` block has already
     * finished building, so every endpoint registered in it is always present. Typical use
     * is from an OpenAPI spec handler:
     * ```
     * handle(openApiFile, basicAuth) { _ ->
     *     success(docs.specJson(apis()))
     * }
     * ```
     */
    fun apis(): List<Http<*, *, *, *, *>> =
        underlying.map { it.api }
}
