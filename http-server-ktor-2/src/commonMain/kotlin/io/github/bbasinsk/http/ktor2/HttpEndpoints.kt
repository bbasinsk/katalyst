package io.github.bbasinsk.http.ktor2

import io.github.bbasinsk.http.Http
import io.github.bbasinsk.http.HttpEndpoint
import io.github.bbasinsk.http.Request
import io.github.bbasinsk.http.Response
import io.github.bbasinsk.http.ResponseScope
import io.github.bbasinsk.http.openapi.Info
import io.github.bbasinsk.http.openapi.Server
import io.ktor.server.application.ApplicationCall
import io.ktor.server.routing.Routing
import io.ktor.util.KtorDsl

fun HttpEndpoints.httpEndpoints(builder: HttpEndpoints.() -> Unit) = apply(builder)

data class HttpEndpoints(
    val underlying: MutableList<HttpEndpoint<*, *, *, *, Unit, ApplicationCall>> = mutableListOf(),
    var openApiBuilder: OpenApiBuilder? = null
) {

    fun openApi(
        info: Info,
        servers: List<Server> = emptyList(),
        jsonSpecPath: String = "/openapi.json"
    ) {
        openApiBuilder = OpenApiBuilder(jsonSpecPath, info, servers)
    }

    @KtorDsl
    fun <Path, Input, Error, Output> handle(
        api: Http<Path, Input, Error, Output, Unit>,
        handler: suspend ResponseScope<Error, Output>.(request: Request<Path, Input, Unit, ApplicationCall>) -> Response<Error, Output>
    ): HttpEndpoint<Path, Input, Error, Output, Unit, ApplicationCall> =
        HttpEndpoint(api, null, handler).also { underlying.add(it) }

    internal fun configure(): Routing.() -> Unit = {
        underlying.forEach { httpEndpointToRoute(it) }
    }

    internal fun apis(): List<Http<*, *, *, *, *>> =
        underlying.map { it.api }
}
