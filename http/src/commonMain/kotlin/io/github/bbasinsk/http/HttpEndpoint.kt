package io.github.bbasinsk.http

data class HttpEndpoint<Params, Input, Error, Output, Auth, Context>(
    val api: Http<Params, Input, Error, Output, Auth>,
    val authHandler: AuthHandler<Auth>?,
    val handle: suspend ResponseScope<Error, Output>.(request: Request<Params, Input, Auth, Context>) -> Response<Error, Output>
) {
    suspend fun respond(request: Request<Params, Input, Auth, Context>): Response<Error, Output> =
        ResponseScope<Error, Output>().handle(request)
}
