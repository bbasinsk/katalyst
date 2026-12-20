package io.github.bbasinsk.http.ktor3

import io.github.bbasinsk.http.AuthHandler
import io.github.bbasinsk.http.AuthResult
import io.github.bbasinsk.http.AuthSchema
import io.github.bbasinsk.http.BodySchema
import io.github.bbasinsk.http.ContentType
import io.github.bbasinsk.http.Http
import io.github.bbasinsk.http.HttpEndpoint
import io.github.bbasinsk.http.HttpMethod
import io.github.bbasinsk.http.ParamError
import io.github.bbasinsk.http.ParamsSchema
import io.github.bbasinsk.http.PathParam
import io.github.bbasinsk.http.PathSegment
import io.github.bbasinsk.http.Request
import io.github.bbasinsk.http.Response
import io.github.bbasinsk.http.ResponseSchema
import io.github.bbasinsk.http.ResponseStatus
import io.github.bbasinsk.http.SSEEvent
import io.github.bbasinsk.schema.*
import io.github.bbasinsk.schema.avro.BinaryDeserialization.deserializeIgnoringSchemaId
import io.github.bbasinsk.schema.avro.BinarySerialization.serialize
import io.github.bbasinsk.schema.json.InvalidJson
import io.github.bbasinsk.schema.json.decodeFromJsonBytes
import io.github.bbasinsk.schema.json.decodeFromJsonString
import io.github.bbasinsk.schema.json.encodeToJsonBytes
import io.github.bbasinsk.schema.json.encodeToJsonString
import io.github.bbasinsk.validation.*
import io.ktor.http.*
import io.ktor.http.HttpStatusCode.Companion.UnprocessableEntity
import io.ktor.http.content.*
import io.ktor.server.plugins.compression.appliedDecoders
import io.ktor.server.request.*
import io.ktor.utils.io.charsets.Charsets
import io.ktor.utils.io.core.String
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.*
import io.ktor.utils.io.core.*
import io.ktor.utils.io.jvm.javaio.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.io.EOFException
import kotlinx.io.readByteArray

fun <Path, Input, Error, Output, Auth> RoutingNode.httpEndpointToRoute(
    endpoint: HttpEndpoint<Path, Input, Error, Output, Auth, RoutingCall>
): Route =
    endpoint.api.toRoute(this)
        .withChildren(httpRoutingHandler(endpoint))

private fun RoutingNode.withChildren(handler: RoutingHandler): Route =
    parent?.withChildren(handler)?.createChild(selector)?.also { it.handle(handler) } ?: this

private fun <Params, Input, Error, Output, Auth> Http<Params, Input, Error, Output, Auth>.toRoute(parent: RoutingNode): RoutingNode =
    RoutingNode(
        parent = params.toRoute(parent),
        selector = HttpMethodRouteSelector(io.ktor.http.HttpMethod.parse(method.name)),
        environment = parent.environment,
        developmentMode = parent.developmentMode
    )

private fun ParamsSchema<*>.toSelector(): RouteSelector? =
    when (this) {
        is PathParam -> PathSegmentParameterRouteSelector(param.name())
        is PathSegment -> PathSegmentConstantRouteSelector(name)
        else -> null
    }

private fun ParamsSchema<*>.toRoute(parent: RoutingNode): RoutingNode =
    pathSchemas().mapNotNull { it.toSelector() }.fold(parent) { route, selector ->
        RoutingNode(
            parent = route,
            selector = selector,
            environment = parent.environment,
            developmentMode = parent.developmentMode
        )
    }

private fun <Path, Input, Error, Output, Auth> httpRoutingHandler(
    endpoint: HttpEndpoint<Path, Input, Error, Output, Auth, RoutingCall>
): RoutingHandler = interceptor@{
    if (call.request.httpMethod != endpoint.api.method.toKtorMethod()) {
        return@interceptor call.respond(HttpStatusCode.MethodNotAllowed)
    }

    val rawPath = call.request.path()
        .split("/")
        .filter { it.isNotBlank() }
        .map { it.decodeURLPart() }
    val headers = call.request.headers.entries().associate { it.key to it.value }
    val query = call.request.queryParameters.entries().associate { it.key to it.value }
    val path: Path = endpoint.api.params.parse(rawPath.toMutableList(), headers, query).getOrElse { errors ->
        return@interceptor call.respondJson(HttpStatusCode.BadRequest, Schema.list(ParamError.schema), errors)
    }

    // A token check that throws is an outage, not a rejected credential: answer 500 so the client keeps its token.
    // A timeout inside the check is such a throw; cancellation of the request itself still propagates.
    val authResult = try {
        handleAuth(endpoint.api.auth, endpoint.authHandler, call.request.headers, call.request.cookies, query)
    } catch (e: Throwable) {
        currentCoroutineContext().ensureActive()
        return@interceptor call.respondInternalServerError("Token check failed", e)
    }
    val auth: Auth = when (authResult) {
        is AuthResult.Success -> authResult.principal
        is AuthResult.Unauthorized -> return@interceptor call.respond(HttpStatusCode.Unauthorized)
        is AuthResult.Challenge -> {
            call.response.header(HttpHeaders.WWWAuthenticate, authResult.wwwAuthenticate)
            return@interceptor call.respond(HttpStatusCode.Unauthorized)
        }
        is AuthResult.Redirect -> return@interceptor call.respondRedirect(authResult.location)
    }

    val received = try {
        call.receiveRequest(endpoint.api.input)
    } catch (e: Exception) {
        if (e.endedRequestBody()) return@interceptor call.respondClientClosed(e)
        throw e
    }
    val input = received.getOrElse { errors ->
        errors.onEach { call.application.environment.log.warn(it.message) }
        return@interceptor call.respondJson(UnprocessableEntity, Schema.list(SchemaError.schema), errors)
    }

    val response = try {
        endpoint.respond(Request(path, input, auth, call))
    } catch (e: Exception) {
        return@interceptor call.respondHandlerFailure(e)
    }

    return@interceptor try {
        when (response) {
            is Response.CompletionError -> call.respondSchema(endpoint.api.error, response.value)
            is Response.CompletionSuccess -> call.respondSchema(endpoint.api.output, response.value)
            is Response.StreamingError -> {
                val sseSchema = endpoint.api.error.findEventStream() ?: error(
                    "Handler returned StreamingError but error schema has no SSE variant. " +
                            "Add sse(<status>) { ... } to your error schema, or use oneOf(..., sse(<status>) { ... })."
                )
                call.respondSSE(sseSchema.status, sseSchema.bodySchema, response.events)
            }

            is Response.StreamingSuccess -> {
                val sseSchema = endpoint.api.output.findEventStream() ?: error(
                    "Handler returned StreamingSuccess but output schema has no SSE variant. " +
                            "Add sse(<status>) { ... } to your output schema, or use oneOf(..., sse(<status>) { ... })."
                )
                call.respondSSE(sseSchema.status, sseSchema.bodySchema, response.events)
            }
        }
    } catch (e: Exception) {
        if (e.cancelsThisCall() || e.isChannelClosedException()) call.respondClientClosed(e)
        else call.respondHandlerFailure(e)
    }
}

private suspend fun RoutingCall.respondHandlerFailure(e: Exception) {
    when {
        response.isCommitted && e is CancellationException -> Unit
        response.isCommitted -> application.environment.log.error("Endpoint handler failed after responding", e)
        else -> respondInternalServerError("Unhandled exception in endpoint handler", e)
    }
}

private suspend fun Exception.cancelsThisCall() =
    this is CancellationException && !currentCoroutineContext().isActive

private fun Exception.endedRequestBody() =
    this is CancellationException ||
        isChannelClosedException() ||
        generateSequence<Throwable>(this) { it.cause }.any { it is EOFException }

private val ClientClosedRequest = HttpStatusCode(499, "Client Closed Request")

private suspend fun RoutingCall.respondClientClosed(cause: Exception) {
    application.environment.log.info("Client closed the request: ${cause.message}")
    if (!response.isCommitted) withContext(NonCancellable) { respond(ClientClosedRequest) }
}

private suspend fun RoutingCall.respondInternalServerError(message: String, cause: Throwable) {
    application.environment.log.error(message, cause)
    respondText(
        text = "Internal Server Error",
        contentType = io.ktor.http.ContentType.Text.Plain,
        status = HttpStatusCode.InternalServerError
    )
}

private suspend fun <A> RoutingCall.respondSchema(response: ResponseSchema<A>, value: A) =
    respondSchema(HttpStatusCode.fromValue(response.getStatus(value).code), response.getSchema(value), value)

private fun HttpMethod.toKtorMethod(): io.ktor.http.HttpMethod =
    when (this) {
        HttpMethod.GET -> io.ktor.http.HttpMethod.Get
        HttpMethod.POST -> io.ktor.http.HttpMethod.Post
        HttpMethod.PUT -> io.ktor.http.HttpMethod.Put
        HttpMethod.DELETE -> io.ktor.http.HttpMethod.Delete
        HttpMethod.PATCH -> io.ktor.http.HttpMethod.Patch
        HttpMethod.HEAD -> io.ktor.http.HttpMethod.Head
        HttpMethod.OPTIONS -> io.ktor.http.HttpMethod.Options
    }

@Suppress("UNCHECKED_CAST")
private suspend fun <A> RoutingCall.receiveRequest(request: BodySchema<A>): Validation<SchemaError, A> =
    when (request) {
        is BodySchema.WithMetadata -> receiveRequest(request.schema)
        is BodySchema.Single -> if (request.schema() is Schema.Empty) {
            Validation.valid(null) as Validation<SchemaError, A>
        } else when (request.contentType) {
            is ContentType.Image -> Validation.valid(receiveBody()) as Validation<SchemaError, A>
            ContentType.Avro -> receiveAvro(request.schema())
            ContentType.Json -> receiveJson(request.schema()).mapInvalid { SchemaError(it.reason()) }
            ContentType.MultipartFormData -> Validation.requireNotNull(request.schema() as? Schema.Record<A>) {
                SchemaError("MultipartFormData must be Schema.Record, found ${request.schema()::class.simpleName}")
            }.andThen {
                receiveMultipart(it)
            }

            ContentType.FormUrlEncoded -> Validation.requireNotNull(request.schema() as? Schema.Record<A>) {
                SchemaError("FormUrlEncoded must be Schema.Record, found ${request.schema()::class.simpleName}")
            }.andThen {
                receiveFormUrlEncoded(it)
            }

            ContentType.Plain -> Validation.fromResult(request.schema().decodePrimitiveString(receiveBodyText())) {
                SchemaError(it.message ?: "Error decoding")
            }

            ContentType.Html -> Validation.fromResult(request.schema().decodePrimitiveString(receiveBodyText())) {
                SchemaError(it.message ?: "Error decoding")
            }

            ContentType.EventStream -> Validation.invalid(
                SchemaError("EventStream cannot be used as request content type")
            )
        }
    }

private suspend fun RoutingCall.receiveBody(): ByteArray {
    val body = receive<ByteArray>()
    val declared = request.contentLength().takeUnless { wasDecoded() }
    if (declared != null && body.size < declared) throw EOFException("Request body ended after ${body.size} of $declared bytes")
    return body
}

private fun RoutingCall.wasDecoded() =
    request.header(HttpHeaders.ContentEncoding) != null || request.appliedDecoders.isNotEmpty()

private suspend fun RoutingCall.receiveBodyText(): String =
    String(receiveBody(), charset = request.contentCharset() ?: Charsets.UTF_8)

private suspend fun <A> RoutingCall.receiveAvro(schema: Schema<A>): Validation<SchemaError, A> =
    schema.deserializeIgnoringSchemaId(receiveBody()).mapInvalid { SchemaError(it.reason()) }

private suspend fun <A> RoutingCall.receiveJson(schema: Schema<A>): Validation<InvalidJson, A> =
    schema.decodeFromJsonBytes(receiveBody())

private suspend fun <A> RoutingCall.receiveMultipart(schema: Schema.Record<A>): Validation<SchemaError, A> {
    val schemaFields = schema.unsafeFields
    val errors = mutableListOf<SchemaError>()
    fun Validation<String, Any?>.record(field: Field<A, *>, put: (Any?) -> Unit) =
        fold(put) { reasons -> reasons.forEach { errors += SchemaError("Error decoding part '${field.name}': $it") } }

    val partValues = buildMap<Field<A, *>, Any?> {
        receiveMultipart().forEachPart { part ->
            val field = schemaFields.find { it.name == part.name } ?: return@forEachPart
            when (val fieldSchema = field.schema) {
                is Schema.Collection<*> -> {
                    val prev = get(field) as? List<Any?> ?: emptyList()
                    part.receivePart(fieldSchema.itemSchema).record(field) { put(field, prev.plus(it)) }
                }

                else -> part.receivePart(fieldSchema).record(field) { put(field, it) }
            }
        }
        // A field with no part takes its absence rule: the default, null, or an error.
        schemaFields.filter { it !in this && it.schema !is Schema.Collection<*> }.forEach { field ->
            (null as PartData?).receivePart(field.schema).record(field) { put(field, it) }
        }
    }
    return if (errors.isEmpty()) schema.constructRequest(schemaFields.map { partValues[it] })
    else Validation.Invalid(errors)
}

@Suppress("UNCHECKED_CAST")
private suspend fun <A> RoutingCall.receiveFormUrlEncoded(schema: Schema.Record<A>): Validation<SchemaError, A> {
    val params = parseQueryString(receiveBodyText())
    val schemaFields = schema.unsafeFields
    val fieldValues = schemaFields.map { field ->
        val values = params.getAll(field.name)
        when (val fieldSchema = field.schema) {
            is Schema.Collection<*> -> values?.map { v ->
                fieldSchema.itemSchema.decodePrimitiveString(v).getOrElse { e ->
                    return Validation.invalid(SchemaError("Error decoding field '${field.name}': ${e.message}"))
                }
            } ?: emptyList<Any?>()

            else -> fieldSchema.decodePrimitiveString(values?.firstOrNull()).getOrElse { e ->
                return Validation.invalid(SchemaError("Error decoding field '${field.name}': ${e.message}"))
            }
        }
    }

    return schema.constructRequest(fieldValues)
}

private fun <A> Schema.Record<A>.constructRequest(values: List<Any?>): Validation<SchemaError, A> =
    Validation.fromResult(tryConstruct(values)) { e -> SchemaError("Error constructing ${metadata.name}: ${e.message}") }

@Suppress("UNCHECKED_CAST")
private fun <A> PartData?.receivePart(schema: Schema<A>): Validation<String, A> {
    return when (schema) {
        is Schema.Bytes -> {
            when (this) {
                is PartData.FileItem -> Validation.valid(provider().toInputStream().readBytes()) as Validation<String, A>
                is PartData.BinaryItem -> Validation.valid(provider().readByteArray()) as Validation<String, A>
                is PartData.BinaryChannelItem -> Validation.valid(provider().toInputStream().readBytes()) as Validation<String, A>
                is PartData.FormItem -> Validation.invalid("Found part of type '${this::class.simpleName}', expected FileItem or BinaryItem for Bytes schema")
                null -> Validation.invalid("Missing required part for schema")
            }
        }

        is Schema.Default -> if (this == null) Validation.valid(schema.default) else receivePart(schema.schema)
        is Schema.Empty -> Validation.valid(null as A)
        is Schema.Lazy -> receivePart(schema.schema())
        is Schema.Metadata -> receivePart(schema.schema)
        is Schema.Primitive -> when (this) {
            is PartData.FormItem -> Validation.fromResult(schema.decodePrimitiveString(value)) { e -> e.message ?: "Error decoding part value" }
            null -> Validation.invalid("Missing required part for schema")
            else -> Validation.invalid("Found part of type '${this::class.simpleName}', expected FormItem for primitive schema")
        }

        is Schema.Dynamic, is Schema.Union, is Schema.Record, is Schema.StringMap<*> -> when (this) {
            is PartData.FormItem -> schema.decodeFromJsonString(value).mapInvalid { it.reason() }
            null -> Validation.invalid("Missing required part for schema")
            else -> Validation.invalid("Found part of type '${this::class.simpleName}', expected FormItem for primitive schema")
        }

        is Schema.Collection<*> -> when (this) {
            is PartData.FormItem -> TODO()
            null -> Validation.invalid("Missing required part for schema")
            else -> Validation.invalid("Found part of type '${this::class.simpleName}', expected FormItem for primitive schema")
        }

        is Schema.Optional<*> -> when {
            isNullOrEmpty() -> Validation.valid(null as A)
            else -> this.receivePart(schema.schema) as Validation<String, A>
        }

        is Schema.OrElse<A, *> -> receivePart(schema.preferred)
        is Schema.Transform<A, *> -> receivePart(schema.schema).andThen {
            Validation.fromResult(schema.unsafeDecode(it)) { e ->
                e.message ?: "Error decoding part value"
            }
        }
    }
}

private fun PartData?.isNullOrEmpty(): Boolean =
    when (this) {
        null -> true
        is PartData.FileItem -> provider().availableForRead == 0
        is PartData.BinaryItem -> provider().remaining == 0L
        is PartData.BinaryChannelItem -> provider().availableForRead == 0
        is PartData.FormItem -> value.isEmpty()
    }

private suspend fun <A> RoutingCall.respondSchema(status: HttpStatusCode, schema: BodySchema<A>, value: A) {
    when (schema) {
        is BodySchema.WithMetadata -> respondSchema(status, schema.schema, value)
        is BodySchema.Single -> when (schema.contentType) {
            is ContentType.Image -> respondBytes(contentType = schema.contentType.toKtorContentType(), status = status, bytes = value as ByteArray)
            ContentType.Json ->
                if (schema.schema is Schema.Bytes) {
                    // bytes(ContentType.Json) is modeled as Single(Schema.Bytes, Json), so
                    // A is always ByteArray here — the handler hands back pre-serialized JSON
                    // that should be written verbatim instead of re-encoded through the schema.
                    @Suppress("UNCHECKED_CAST")
                    respondBytes(value as ByteArray, io.ktor.http.ContentType.Application.Json, status)
                } else {
                    respondJson(status, schema.schema(), value)
                }
            ContentType.Avro -> respondAvro(status, schema.schema(), value)
            ContentType.Plain -> respondText(schema.schema.encodePrimitiveString(value).getOrThrow(), schema.contentType.toKtorContentType(), status)
            ContentType.Html -> respondText(schema.schema.encodePrimitiveString(value).getOrThrow(), schema.contentType.toKtorContentType(), status)
            ContentType.MultipartFormData -> error("MultipartFormData is not supported as response type")
            ContentType.FormUrlEncoded -> error("FormUrlEncoded is not supported as response type")
            ContentType.EventStream -> error("EventStream responses should use Response.StreamingSuccess/StreamingError")
        }
    }
}

private fun ContentType.toKtorContentType(): io.ktor.http.ContentType =
    io.ktor.http.ContentType(this.contentType, this.contentSubtype)

private suspend fun <A> RoutingCall.respondJson(status: HttpStatusCode, schema: Schema<A>, value: A) {
    respondBytes(schema.encodeToJsonBytes(value), io.ktor.http.ContentType.Application.Json, status)
}

private suspend fun <A> RoutingCall.respondAvro(status: HttpStatusCode, schema: Schema<A>, value: A) =
    when (val bytes = schema.serialize(1, value)) {
        null -> respond(status)
        else -> respondBytes(bytes, io.ktor.http.ContentType.Application.OctetStream, status)
    }

data class SchemaError(
    val message: String
) {
    companion object {
        val schema = Schema.string().transform({ SchemaError(it) }) { it.message }
    }
}

/**
 * Responds with a Server-Sent Events (SSE) stream.
 *
 * Uses [OutgoingContent.WriteChannelContent] to write directly to the [ByteWriteChannel],
 * avoiding the Writer/OutputStream layer whose implicit close/flush can throw
 * [io.ktor.utils.io.ClosedByteChannelException] when the HTTP/2 stream has already closed.
 */
private suspend fun <A> RoutingCall.respondSSE(
    responseStatus: ResponseStatus,
    bodySchema: BodySchema<A>,
    events: Flow<SSEEvent<A>>
) {
    val routingCall = this
    respond(object : OutgoingContent.WriteChannelContent() {
        override val contentType = io.ktor.http.ContentType.Text.EventStream
        override val status = HttpStatusCode.fromValue(responseStatus.code)

        override suspend fun writeTo(channel: ByteWriteChannel) {
            try {
                events.collect { event ->
                    channel.writeSSEEvent(bodySchema, event)
                }
            } catch (e: Exception) {
                if (e.cancelsThisCall()) throw e
                if (channel.isClosedForWrite) return
                runCatching {
                    channel.writeFully("event: error\ndata: An error occurred\n\n".encodeToByteArray())
                    channel.flush()
                }
                routingCall.application.environment.log.error("An error occurred writing an SSE event", e)
            }
        }
    })
}

/**
 * Checks if the exception (or its cause chain) indicates a closed channel,
 * which typically means the client disconnected.
 */
internal expect fun Throwable.isChannelClosedException(): Boolean

/**
 * Writes a single SSE event directly to the channel as UTF-8 bytes.
 * Handles multi-line data by prefixing each line with "data: " as per SSE spec.
 */
private suspend fun <A> ByteWriteChannel.writeSSEEvent(bodySchema: BodySchema<A>, event: SSEEvent<A>) {
    val text = buildString {
        event.comment?.let { appendLine(": $it") }
        event.id?.let { appendLine("id: $it") }
        event.event?.let { appendLine("event: $it") }
        event.retry?.let { appendLine("retry: $it") }
        val data = event.data
        when {
            data != null -> {
                val serialized = serializeEventData(bodySchema, data)
                serialized.lines().forEach { line ->
                    appendLine("data: $line")
                }
            }
            event.comment != null -> appendLine("data:") // Empty data for keepalive to trigger client event
        }
        appendLine()
    }
    writeFully(text.encodeToByteArray())
    flush()
}

/**
 * Serializes event data according to the body schema.
 */
@Suppress("UNCHECKED_CAST")
private fun <A> serializeEventData(bodySchema: BodySchema<A>, data: A): String {
    return when (bodySchema) {
        is BodySchema.WithMetadata -> serializeEventData(bodySchema.schema, data)
        is BodySchema.Single -> when (bodySchema.contentType) {
            ContentType.Json -> bodySchema.schema().encodeToJsonString(data)
            ContentType.Plain -> bodySchema.schema().encodePrimitiveString(data).getOrThrow()
            ContentType.Html -> bodySchema.schema().encodePrimitiveString(data).getOrThrow()
            ContentType.Avro -> error("Avro serialization is not supported for SSE")
            is ContentType.Image -> error("Image content type is not supported for SSE")
            ContentType.MultipartFormData -> error("MultipartFormData is not supported for SSE")
            ContentType.FormUrlEncoded -> error("FormUrlEncoded is not supported for SSE")
            ContentType.EventStream -> error("EventStream content type should not be used for event data serialization")
        }
    }
}

/**
 * Handles authentication based on the auth schema and handler.
 */
@Suppress("UNCHECKED_CAST")
private suspend fun <A> handleAuth(
    schema: AuthSchema<A>,
    authHandler: AuthHandler<*>?,
    headers: io.ktor.http.Headers,
    cookies: RequestCookies,
    queryParams: Map<String, List<String>>
): AuthResult<A> = when (schema) {
    is AuthSchema.None -> AuthResult.Success(Unit as A)

    is AuthSchema.Optional<*> -> {
        val innerResult = handleAuth(schema.inner, authHandler, headers, cookies, queryParams)
        AuthResult.Success((innerResult as? AuthResult.Success)?.principal as A)
    }

    is AuthSchema.Bearer, is AuthSchema.Basic, is AuthSchema.ApiKeyHeader,
    is AuthSchema.Cookie, is AuthSchema.OneOf -> {
        val token = extractToken(schema, headers, cookies)
        invokeHandler(authHandler, token)
    }
}

@Suppress("UNCHECKED_CAST")
private suspend fun <A> invokeHandler(handler: AuthHandler<*>?, token: String?): AuthResult<A> {
    val typedHandler = handler as? AuthHandler<A> ?: return AuthResult.Unauthorized
    return typedHandler.handle(token)
}

private fun extractToken(
    schema: AuthSchema<*>,
    headers: io.ktor.http.Headers,
    cookies: RequestCookies
): String? = when (schema) {
    is AuthSchema.Bearer<*> -> extractBearerToken(headers)
    is AuthSchema.Basic<*> -> extractBasicCredentials(headers)
    is AuthSchema.ApiKeyHeader<*> -> headers[schema.headerName]
    is AuthSchema.Cookie<*> -> cookies[schema.cookieName]
    is AuthSchema.None -> null
    is AuthSchema.Optional<*> -> extractToken(schema.inner, headers, cookies)
    is AuthSchema.OneOf<*> -> schema.schemes.firstNotNullOfOrNull { extractToken(it, headers, cookies) }
}

private fun extractBearerToken(headers: io.ktor.http.Headers): String? =
    headers["Authorization"]
        ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
        ?.substring(7)

private fun extractBasicCredentials(headers: io.ktor.http.Headers): String? =
    headers["Authorization"]
        ?.takeIf { it.startsWith("Basic ", ignoreCase = true) }
        ?.substring(6)
