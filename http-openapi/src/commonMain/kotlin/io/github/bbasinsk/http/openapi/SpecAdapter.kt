package io.github.bbasinsk.http.openapi

import io.github.bbasinsk.http.*
import io.github.bbasinsk.schema.Absence
import io.github.bbasinsk.schema.Case
import io.github.bbasinsk.schema.DefinitionNameResolver
import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.absence
import io.github.bbasinsk.schema.json.JsonEncodingConfig
import io.github.bbasinsk.schema.json.kotlinx.encodeToJsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

private fun <V> Map<String, V>.sortedByKey(): Map<String, V> =
    entries.sortedBy { it.key }.associate { it.key to it.value }

fun List<Http<*, *, *, *, *>>.toOpenApiSpec(info: Info, servers: List<Server> = emptyList()): OpenAPI {
    val resolver = DefinitionNameResolver()
    return OpenAPI(
        info = info,
        servers = servers,
        paths = this.toOpenApiPaths(resolver).sortedByKey(),
        components = Components(
            schemas = this.flatMap { it.toComponents(resolver) }.toMap().sortedByKey(),
            securitySchemes = this.collectSecuritySchemes().sortedByKey()
        )
    )
}

private fun AuthSchema<*>.toSecuritySchemes(): List<Pair<String, SecurityScheme>> =
    when (this) {
        is AuthSchema.None -> emptyList()
        is AuthSchema.Bearer<*> -> listOf(schemeName to SecurityScheme(type = "http", scheme = "bearer", bearerFormat = format))
        is AuthSchema.Basic<*> -> listOf(schemeName to SecurityScheme(type = "http", scheme = "basic"))
        is AuthSchema.ApiKeyHeader<*> -> listOf(schemeName to SecurityScheme(type = "apiKey", location = "header", name = headerName))
        is AuthSchema.Cookie<*> -> listOf(schemeName to SecurityScheme(type = "apiKey", location = "cookie", name = cookieName))
        is AuthSchema.Optional<*> -> inner.toSecuritySchemes()
        is AuthSchema.OneOf<*> -> schemes.flatMap { it.toSecuritySchemes() }
    }

private fun List<Http<*, *, *, *, *>>.collectSecuritySchemes(): Map<String, SecurityScheme> =
    flatMap { it.auth.toSecuritySchemes() }.toMap()

private fun Http<*, *, *, *, *>.toSecurityRequirement(): List<Map<String, List<String>>>? {
    val schemes = auth.toSecuritySchemes()
    if (schemes.isEmpty()) return null

    val requirements = schemes.map { (name, _) -> mapOf(name to emptyList<String>()) }

    return if (auth.isOptional()) {
        requirements + emptyMap()
    } else {
        requirements
    }
}

private fun Http<*, *, *, *, *>.toComponents(resolver: DefinitionNameResolver): List<Pair<String, SchemaObject>> {
    val outputSchemas = when (val out = output) {
        is ResponseSchema.EventStream -> listOf(out.bodySchema)
        else -> output.schemaByStatus().values
    }
    val errorSchemas = when (val err = error) {
        is ResponseSchema.EventStream -> listOf(err.bodySchema)
        else -> error.schemaByStatus().values
    }
    val schemas = listOf(input) + outputSchemas + errorSchemas
    return schemas.flatMap { schema ->
        schema.schema().byRefName(outputOptions = OutputOptions(), resolver = resolver).toList()
    }
}

private fun List<Http<*, *, *, *, *>>.toOpenApiPaths(resolver: DefinitionNameResolver): Map<String, Map<String, Operation>> =
    this
        .map { it to it.operation(resolver) }
        .groupBy { (endpoint, _) -> endpoint.params.toFormattedPath() }
        .mapValues { (_, value) ->
            value.associate { (endpoint, operation) ->
                endpoint.method.name.lowercase() to operation
            }.sortedByKey()
        }

private fun ParamsSchema<*>.toFormattedPath(): String =
    pathSchemas().mapNotNull { schema ->
        when (schema) {
            is PathParam -> "{${schema.param.name()}}"
            is PathSegment -> schema.name
            else -> null
        }
    }.joinToString(separator = "/", prefix = "/")

private fun <Params, Input, Error, Output, Auth> Http<Params, Input, Error, Output, Auth>.operation(
    resolver: DefinitionNameResolver
): Operation {
    val responses = when (val out = output) {
        is ResponseSchema.EventStream -> mapOf(
            out.status.code.toString() to out.bodySchema.toServerSentEventStream(resolver)
        )
        else -> (output.schemaByStatus() + error.schemaByStatus()).map { (status, case) ->
            status.code.toString() to case.toResponseObject(status, resolver)
        }.toMap().sortedByKey()
    }

    return Operation(
        summary = metadata.summary,
        tags = metadata.tags.ifEmpty { null },
        deprecated = true.takeIf { metadata.deprecatedReason != null },
        operationId = null,
        parameters = params.pathParams(resolver),
        requestBody = requestBody(this.input, resolver),
        responses = responses,
        security = toSecurityRequirement()
    )
}

fun <A> BodySchema<A>.toResponseObject(status: ResponseStatus, resolver: DefinitionNameResolver): ResponseObject =
    ResponseObject(
        description = status.description,
        content = schema().toContentTypeObject(
            contentType = contentType().mimeType,
            examples = examples().mapValues { (key, value) ->
                ExampleObject(summary = key, value = schema().encodeToJsonElement(value))
            },
            resolver = resolver
        )
    )

/**
 * Converts a BodySchema to a ResponseObject for Server-Sent Events (SSE) endpoints.
 * Uses text/event-stream content type and documents the data payload schema.
 */
fun <A> BodySchema<A>.toServerSentEventStream(resolver: DefinitionNameResolver): ResponseObject =
    ResponseObject(
        description = "Server-Sent Events stream",
        content = schema().toContentTypeObject(
            contentType = "text/event-stream",
            examples = examples().mapValues { (key, value) ->
                ExampleObject(summary = key, value = schema().encodeToJsonElement(value))
            },
            resolver = resolver
        )
    )

private fun <A> ParamsSchema<A>.pathParams(resolver: DefinitionNameResolver): List<Parameter> =
    when (this) {
        is ParamsSchema.Combine<*, *> -> left.pathParams(resolver) + right.pathParams(resolver)
        is ParamsSchema.CombineEmpty<*> -> path.pathParams(resolver) + other.pathParams(resolver)
        is EmptyPathSchema.Root -> listOf()
        is EmptyPathSchema.Segment -> prefix.pathParams(resolver)
        is NonEmptyPathSchema.First<*> -> prefix.pathParams(resolver) + listOf(param.toParameter(`in` = "path", resolver = resolver))
        is NonEmptyPathSchema.Segment<*> -> prefix.pathParams(resolver)
        is NonEmptyPathSchema.Next<*, *> -> prefix.pathParams(resolver) + listOf(param.toParameter(`in` = "path", resolver = resolver))
        is ParamsSchema.HeaderSchema -> listOf(param.toParameter(`in` = "header", resolver = resolver))
        is ParamsSchema.QuerySchema -> listOf(param.toParameter(`in` = "query", resolver = resolver))
    }

private fun <A> ParamSchema<A>.toParameter(`in`: String, resolver: DefinitionNameResolver): Parameter =
    Parameter(
        name = this.name(),
        `in` = `in`,
        description = this.description(),
        required = this.schema().absence() == Absence.Required,
        deprecated = this.deprecatedReason() != null,
        schema = this.schema().toSchemaObject(OutputOptions(), resolver),
        examples = examples().mapValues { (key, value) ->
            ExampleObject(summary = key, value = this.schema().encodeToJsonElement(value))
        }
    )

private fun <A> requestBody(request: BodySchema<A>, resolver: DefinitionNameResolver): RequestBody? =
    if (request.schema() is Schema.Empty) {
        null
    } else {
        RequestBody(
            content = request.schema().toContentTypeObject(
                contentType = request.contentType().mimeType,
                examples = request.examples().mapValues { (key, value) ->
                    ExampleObject(summary = key, value = request.schema().encodeToJsonElement(value))
                },
                resolver = resolver
            ),
            required = request.schema().absence() == Absence.Required,
            description = request.description()
        )
    }

// Maps a content type to a schema
private fun <A> Schema<A>.toContentTypeObject(
    contentType: String,
    examples: Map<String, ExampleObject>,
    resolver: DefinitionNameResolver
): Map<String, MediaTypeObject> {
    return when (this) {
        is Schema.Dynamic -> mapOf(
            contentType to MediaTypeObject(
                schema = toSchemaObjectImpl(FieldOptions(ref = true), OutputOptions(), resolver),
                examples = examples.ifEmpty { null }
            )
        )

        is Schema.Bytes -> mapOf(
            contentType to MediaTypeObject(
                schema = toSchemaObjectImpl(FieldOptions(ref = true), OutputOptions(), resolver),
                examples = examples.ifEmpty { null }
            )
        )

        is Schema.Collection<*> -> mapOf(
            contentType to MediaTypeObject(
                schema = toSchemaObjectImpl(FieldOptions(ref = true), OutputOptions(), resolver),
                examples = examples.ifEmpty { null }
            )
        )

        is Schema.Default -> schema.toContentTypeObject(contentType, examples, resolver)
        is Schema.Empty -> mapOf()
        is Schema.Lazy -> schema().toContentTypeObject(contentType, examples, resolver)
        is Schema.Metadata -> schema.toContentTypeObject(contentType, examples, resolver)
        is Schema.Optional<*> -> schema.toContentTypeObject(contentType, examples, resolver)
        is Schema.OrElse<A, *> -> mapOf(
            contentType to MediaTypeObject(
                schema = toSchemaObjectImpl(FieldOptions(ref = true), OutputOptions(), resolver),
                examples = examples.ifEmpty { null }
            )
        )

        is Schema.Primitive -> mapOf(
            contentType to MediaTypeObject(
                schema = toSchemaObjectImpl(FieldOptions(ref = true), OutputOptions(), resolver),
                examples = examples.ifEmpty { null }
            ),
        )

        is Schema.StringMap<*> -> mapOf(
            contentType to MediaTypeObject(
                schema = toSchemaObjectImpl(FieldOptions(ref = true), OutputOptions(), resolver),
                examples = examples.ifEmpty { null }
            )
        )

        is Schema.Transform<A, *> -> schema.toContentTypeObject(contentType, examples, resolver)
        is Schema.Record<*> -> mapOf(
            contentType to MediaTypeObject(
                schema = toSchemaObjectImpl(FieldOptions(ref = true), OutputOptions(), resolver),
                examples = examples.ifEmpty { null }
            )
        )

        is Schema.Union<*> -> mapOf(
            contentType to MediaTypeObject(
                schema = toSchemaObjectImpl(FieldOptions(ref = true), OutputOptions(), resolver),
                examples = examples.ifEmpty { null }
            )
        )
    }
}

data class FieldOptions(
    val ref: Boolean = false,
    val nullable: Boolean? = null,
    val description: String? = null
)

// Identity-based collections using === (needed because Schema types are data classes)
private class IdentitySet<T> {
    private val items = mutableListOf<T>()
    fun contains(item: T): Boolean = items.any { it === item }
    fun add(item: T): Boolean = if (contains(item)) false else { items.add(item); true }
}

private class IdentityMap<K, V> {
    private val entries = mutableListOf<Pair<K, V>>()
    operator fun get(key: K): V? = entries.firstOrNull { it.first === key }?.second
    operator fun set(key: K, value: V) {
        entries.removeAll { it.first === key }
        entries.add(key to value)
    }
    fun remove(key: K) { entries.removeAll { it.first === key } }
}

private fun containsReference(schema: Schema<*>, target: Schema.Union<*>, visited: IdentitySet<Schema<*>> = IdentitySet()): Boolean {
    if (!visited.add(schema)) return false
    return when (schema) {
        is Schema.Lazy -> containsReference(schema.schema(), target, visited)
        is Schema.Union<*> -> schema === target || schema.unsafeCases.any { containsReference(it.schema, target, visited) }
        is Schema.Record<*> -> schema.unsafeFields.any { containsReference(it.schema, target, visited) }
        is Schema.Collection<*> -> containsReference(schema.itemSchema, target, visited)
        is Schema.Optional<*> -> containsReference(schema.schema, target, visited)
        is Schema.Metadata<*> -> containsReference(schema.schema, target, visited)
        is Schema.Default<*> -> containsReference(schema.schema, target, visited)
        is Schema.Transform<*, *> -> containsReference(schema.schema, target, visited)
        is Schema.OrElse<*, *> -> containsReference(schema.preferred, target, visited) || containsReference(schema.fallback, target, visited)
        is Schema.StringMap<*> -> containsReference(schema.valueSchema, target, visited)
        is Schema.Empty, is Schema.Bytes, is Schema.Dynamic, is Schema.Primitive -> false
    }
}

private class InlineUnrollState(val maxDepth: Int) {
    // Maps each union currently being expanded to its remaining recursion depth
    private val expandingUnions = IdentityMap<Schema.Union<*>, Int>()
    // Caches terminal cases per union to avoid redundant containsReference traversals
    private val terminalCaseCache = IdentityMap<Schema.Union<*>, List<Case<*, *>>>()

    fun terminalCases(union: Schema.Union<*>): List<Case<*, *>> =
        terminalCaseCache[union] ?: union.unsafeCases.filter { !containsReference(it.schema, union) }.also {
            terminalCaseCache[union] = it
        }

    /** Returns null at terminal depth to signal only terminal cases should be used. */
    inline fun <T> withExpansion(union: Schema.Union<*>, block: () -> T): T? {
        val remainingDepth = expandingUnions[union]
        return when {
            remainingDepth != null && remainingDepth <= 0 -> null // at terminal depth
            remainingDepth != null -> {
                expandingUnions[union] = remainingDepth - 1
                try { block() } finally { expandingUnions[union] = remainingDepth }
            }
            else -> {
                expandingUnions[union] = maxDepth
                try { block() } finally { expandingUnions.remove(union) }
            }
        }
    }
}

data class OutputOptions(
    // Really for google gemini structured output
    val inlineRefs: Boolean = false,
    val useAnyOf: Boolean = false,
    val usePropertyOrdering: Boolean = false,
    val supportsStringFormat: (String) -> Boolean = { true },
    // Whether `x-` keys are allowed, such as `x-katalyst-fallbacks`
    val supportsVendorExtensions: Boolean = true,
    val maxRecursionDepth: Int? = null,
) {
    init {
        require(maxRecursionDepth == null || maxRecursionDepth >= 0) { "maxRecursionDepth must be non-negative, got $maxRecursionDepth" }
    }

    companion object {
        val gemini = OutputOptions(
            inlineRefs = true, // because it's a single SchemaObject
            useAnyOf = true, // Does not support oneOf / discriminator
            usePropertyOrdering = true, // https://cloud.google.com/vertex-ai/generative-ai/docs/multimodal/control-generated-output#fields
            maxRecursionDepth = 4, // balances schema size vs nesting depth for Gemini structured output
            supportsVendorExtensions = false, // Rejects unknown fields
            supportsStringFormat = {
                when (it) {
                    // https://ai.google.dev/api/caching#Schema
                    // Supported formats:
                    // for NUMBER type: float, double
                    // for INTEGER type: int32, int64
                    // for STRING type: enum, date-time
                    "enum", "date-time" -> true
                    else -> false
                }
            }
        )
    }
}

fun <A> Schema<A>.toSchemaObject(
    outputOptions: OutputOptions = OutputOptions(),
    resolver: DefinitionNameResolver = DefinitionNameResolver(),
): SchemaObject {
    val unrollState = outputOptions.maxRecursionDepth?.let { InlineUnrollState(maxDepth = it) }
    return toSchemaObjectImpl(FieldOptions(), outputOptions, resolver, unrollState)
}

private fun <A> Schema<A>.toSchemaObjectImpl(
    field: FieldOptions,
    outputOptions: OutputOptions,
    resolver: DefinitionNameResolver,
    unrollState: InlineUnrollState? = null,
): SchemaObject =
    when (this) {
        is Schema.Empty -> error("Unit schema should not be converted to schema object")
        is Schema.Dynamic -> SchemaObject(nullable = field.nullable, description = field.description)
        is Schema.Lazy<A> -> schema().toSchemaObjectImpl(field, outputOptions, resolver, unrollState)

        is Schema.Metadata -> schema.toSchemaObjectImpl(
            field = field.copy(description = field.description ?: this.metadata.description),
            outputOptions = outputOptions,
            resolver = resolver,
            unrollState = unrollState
        )

        is Schema.Bytes -> SchemaObject(nullable = field.nullable, type = "string", format = "binary")
        is Schema.Collection<*> -> SchemaObject(
            nullable = field.nullable,
            type = "array",
            items = itemSchema.toSchemaObjectImpl(FieldOptions(ref = field.ref), outputOptions, resolver, unrollState)
        )

        is Schema.Default -> schema.toSchemaObjectImpl(field, outputOptions, resolver, unrollState)
        is Schema.Optional<*> -> schema.toSchemaObjectImpl(field.copy(nullable = true), outputOptions, resolver, unrollState)

        is Schema.Primitive.Boolean ->
            SchemaObject(nullable = field.nullable, type = "boolean", description = field.description)

        is Schema.Primitive.String ->
            SchemaObject(nullable = field.nullable, type = "string", description = field.description)

        is Schema.Primitive.Double ->
            SchemaObject(nullable = field.nullable, type = "number", format = "double", description = field.description)

        is Schema.Primitive.Float ->
            SchemaObject(nullable = field.nullable, type = "number", format = "float", description = field.description)

        is Schema.Primitive.Int ->
            SchemaObject(nullable = field.nullable, type = "integer", format = "int32", description = field.description)

        is Schema.Primitive.Long ->
            SchemaObject(nullable = field.nullable, type = "integer", format = "int64", description = field.description)

        is Schema.Primitive.Enumeration<*> ->
            SchemaObject(
                nullable = field.nullable,
                type = "string",
                format = "enum",
                enum = values.map { it.toString() },
                description = field.description
            )

        is Schema.OrElse<A, *> ->
            if (outputOptions.supportsVendorExtensions) {
                // OpenAPI 3.0 ignores every key beside `$ref`, so the preferred schema renders inline to carry its fallbacks.
                val inline = preferred.toSchemaObjectImpl(field.copy(ref = false), outputOptions, resolver, unrollState)
                val fallback = fallback.toSchemaObjectImpl(FieldOptions(ref = !outputOptions.inlineRefs), outputOptions, resolver, unrollState)
                inline.copy(fallbacks = inline.fallbacks.orEmpty() + fallback)
            } else {
                preferred.toSchemaObjectImpl(field, outputOptions, resolver, unrollState)
            }

        is Schema.Transform<*, *> -> when {
            metadata.name.lowercase() == "uuid" && outputOptions.supportsStringFormat("uuid") ->
                SchemaObject(type = "string", format = "uuid", nullable = field.nullable)

            metadata.name.lowercase() == "localdate" && outputOptions.supportsStringFormat("date") ->
                SchemaObject(type = "string", format = "date", nullable = field.nullable)

            metadata.name.lowercase() == "instant" && outputOptions.supportsStringFormat("date-time") ->
                SchemaObject(type = "string", format = "date-time", nullable = field.nullable)

            else -> schema.toSchemaObjectImpl(field, outputOptions, resolver, unrollState)
        }

        is Schema.StringMap<*> -> SchemaObject(
            nullable = field.nullable,
            type = "object",
            additionalProperties = valueSchema.toSchemaObjectImpl(
                FieldOptions(ref = field.ref),
                outputOptions,
                resolver,
                unrollState
            ),
        )

        is Schema.Union<*> ->
            if (field.ref) {
                SchemaObject(
                    nullable = field.nullable,
                    ref = refPath(resolver.resolve(this, this.metadata))
                )
            } else {
                if (outputOptions.inlineRefs) {
                    fun buildInlineUnion(casesToExpand: List<Case<*, *>>): SchemaObject {
                        val cases = casesToExpand.map { case ->
                            val commonPropertiesSchema = SchemaObject(
                                type = "object",
                                properties = mapOf(
                                    key to SchemaObject(
                                        type = "string",
                                        enum = listOf(case.name)
                                    )
                                ),
                                required = listOf(key)
                            )

                            val childSchema = case.schema.toSchemaObjectImpl(
                                FieldOptions(ref = false),
                                outputOptions,
                                resolver,
                                unrollState
                            )

                            SchemaObject(
                                allOf = listOf(commonPropertiesSchema, childSchema)
                            )
                        }

                        return if (outputOptions.useAnyOf) {
                            SchemaObject(
                                nullable = field.nullable,
                                anyOf = cases,
                            )
                        } else {
                            SchemaObject(
                                type = "object",
                                nullable = field.nullable,
                                oneOf = cases,
                                discriminator = DiscriminatorObject(
                                    propertyName = key,
                                    mapping = casesToExpand.mapNotNull { case ->
                                        val caseSchemas = case.schema.byRefName(outputOptions = outputOptions, resolver = resolver)
                                        val caseSchema = caseSchemas.toList().firstOrNull()
                                        caseSchema?.run { case.name to refPath(first) }
                                    }.toMap()
                                )
                            )
                        }
                    }

                    if (unrollState != null) {
                        unrollState.withExpansion(this) {
                            buildInlineUnion(unsafeCases)
                        } ?: run {
                            val terminal = unrollState.terminalCases(this)
                            check(terminal.isNotEmpty()) {
                                "Recursive union '${resolver.resolve(this, this.metadata)}' has no terminal (non-recursive) cases and cannot be unrolled"
                            }
                            buildInlineUnion(terminal)
                        }
                    } else {
                        buildInlineUnion(unsafeCases)
                    }
                } else {
                    val caseRefs = unsafeCases.associate { case ->
                        case.name to refPath(caseBaseName(case, resolver).withDiscriminator(key, case.name))
                    }
                    val withDiscriminatorRefs = unsafeCases.map { case ->
                        SchemaObject(ref = caseRefs.getValue(case.name))
                    }

                    if (outputOptions.useAnyOf) {
                        SchemaObject(
                            nullable = field.nullable,
                            anyOf = withDiscriminatorRefs,
                        )
                    } else {
                        SchemaObject(
                            type = "object",
                            nullable = field.nullable,
                            oneOf = withDiscriminatorRefs,
                            discriminator = DiscriminatorObject(
                                propertyName = key,
                                mapping = caseRefs
                            )
                        )
                    }
                }
            }

        is Schema.Record<*> -> {
            if (field.ref) {
                SchemaObject(
                    nullable = field.nullable,
                    ref = refPath(resolver.resolve(this, this.metadata))
                )
            } else {
                val absences = unsafeFields.map { it to it.schema.absence() }
                SchemaObject(
                    type = "object",
                    nullable = field.nullable,
                    properties = absences.associate { (it, absence) ->
                        val property = it.schema.toSchemaObjectImpl(FieldOptions(ref = !outputOptions.inlineRefs), outputOptions, resolver, unrollState)
                        // OpenAPI 3.0 ignores every keyword beside `$ref`, so a reference states no default.
                        it.name to if (absence is Absence.Default && property.ref == null) {
                            property.copy(default = absence.node.jsonDefault())
                        } else {
                            property
                        }
                    },
                    required = absences.filter { (_, absence) -> absence == Absence.Required }.map { (it, _) -> it.name },
                    propertyOrdering = if (outputOptions.usePropertyOrdering) unsafeFields.map { it.name } else null
                )
            }
        }
    }

/** The default as JSON, or `null` when JSON has no number for it, such as NaN. */
@Suppress("UNCHECKED_CAST") // Due to type erasure
private fun Schema.Default<*>.jsonDefault(): JsonElement? =
    (schema as Schema<Any?>)
        .encodeToJsonElement(default, JsonEncodingConfig(allowSpecialFloatingPointValues = true))
        .takeIf { it.isFinite() }

private fun JsonElement.isFinite(): Boolean =
    when (this) {
        is JsonPrimitive -> isString || doubleOrNull?.isFinite() != false
        is JsonArray -> all { it.isFinite() }
        is JsonObject -> values.all { it.isFinite() }
    }

private fun Schema<*>.byRefName(
    nullable: Boolean? = null,
    outputOptions: OutputOptions,
    resolver: DefinitionNameResolver,
): Map<String, SchemaObject> =
    when (this) {
        is Schema.Empty -> emptyMap()
        is Schema.Dynamic -> emptyMap()
        is Schema.Lazy<*> -> schema().byRefName(nullable = nullable, outputOptions = outputOptions, resolver = resolver)
        is Schema.Metadata -> schema.byRefName(nullable = nullable, outputOptions = outputOptions, resolver = resolver)
        is Schema.Bytes -> emptyMap()
        is Schema.Collection<*> -> itemSchema.byRefName(nullable = nullable, outputOptions = outputOptions, resolver = resolver)
        is Schema.Default -> schema.byRefName(nullable = nullable, outputOptions = outputOptions, resolver = resolver)
        is Schema.Optional<*> -> schema.byRefName(nullable = true, outputOptions = outputOptions, resolver = resolver)
        is Schema.OrElse<*, *> -> preferred.byRefName(outputOptions = outputOptions, resolver = resolver) +
            if (outputOptions.supportsVendorExtensions) fallback.byRefName(outputOptions = outputOptions, resolver = resolver) else emptyMap()
        is Schema.Primitive -> emptyMap()
        is Schema.StringMap<*> -> valueSchema.byRefName(nullable = nullable, outputOptions = outputOptions, resolver = resolver)
        is Schema.Transform<*, *> -> schema.byRefName(nullable = nullable, outputOptions = outputOptions, resolver = resolver)

        is Schema.Union<*> -> {
            val unionName = resolver.resolve(this, this.metadata)
            val mainSchema = mapOf(unionName to toSchemaObject(outputOptions, resolver))

            if (resolver.isCurrentlyProcessing(unionName)) {
                mainSchema
            } else {
                resolver.withProcessing(unionName) {
                    if (outputOptions.inlineRefs) {
                        // For inline mode, only generate nested schemas from cases
                        val nestedSchemas = unsafeCases.fold(emptyMap<String, SchemaObject>()) { acc, case ->
                            acc + case.schema.byRefName(nullable, outputOptions, resolver)
                        }
                        mainSchema + nestedSchemas
                    } else {
                        val caseSchemas = unsafeCases.fold(emptyMap<String, SchemaObject>()) { acc, case ->
                            val baseSchemaName = caseBaseName(case, resolver)
                            val withDiscriminatorSchemaName = baseSchemaName.withDiscriminator(key, case.name)

                            val discriminatorSchema = SchemaObject(
                                type = "object",
                                properties = mapOf(
                                    key to SchemaObject(
                                        type = "string",
                                        enum = listOf(case.name)
                                    )
                                ),
                                required = listOf(key)
                            )

                            val withDiscriminatorSchema = SchemaObject(
                                allOf = listOf(
                                    discriminatorSchema,
                                    SchemaObject(ref = refPath(baseSchemaName))
                                )
                            )

                            val baseSchemas = case.schema.byRefName(nullable, outputOptions, resolver)
                            acc + if (baseSchemaName in baseSchemas) {
                                baseSchemas + (withDiscriminatorSchemaName to withDiscriminatorSchema)
                            } else {
                                baseSchemas + mapOf(
                                    baseSchemaName to case.schema.toSchemaObjectImpl(FieldOptions(), outputOptions, resolver),
                                    withDiscriminatorSchemaName to withDiscriminatorSchema
                                )
                            }
                        }

                        mainSchema + caseSchemas
                    }
                }
            }
        }

        is Schema.Record<*> -> {
            val name = resolver.resolve(this, this.metadata)
            if (resolver.isCurrentlyProcessing(name)) {
                mapOf(name to toSchemaObjectImpl(FieldOptions(), outputOptions, resolver))
            } else {
                resolver.withProcessing(name) {
                    unsafeFields.fold(
                        mapOf(name to toSchemaObjectImpl(FieldOptions(), outputOptions, resolver))
                    ) { acc, field ->
                        acc + field.schema.byRefName(nullable, outputOptions, resolver)
                    }
                }
            }
        }
    }

private fun Schema<*>.referenceName(resolver: DefinitionNameResolver): String? =
    when (this) {
        is Schema.Record<*> -> resolver.resolve(this, metadata)
        is Schema.Union<*> -> resolver.resolve(this, metadata)
        is Schema.Lazy<*> -> schema().referenceName(resolver)
        is Schema.Metadata<*> -> schema.referenceName(resolver)
        is Schema.Default<*> -> schema.referenceName(resolver)
        is Schema.Optional<*> -> schema.referenceName(resolver)
        is Schema.OrElse<*, *> -> preferred.referenceName(resolver)
        else -> null
    }

private fun Schema.Union<*>.caseBaseName(case: Case<*, *>, resolver: DefinitionNameResolver): String =
    case.schema.referenceName(resolver) ?: "${resolver.resolve(this, metadata)}.${case.name}"

private fun String.withDiscriminator(key: String, value: String): String =
    if (key == "type" && value == substringBefore(".of.").substringAfterLast('.')) {
        "${this}WithDiscriminator"
    } else {
        // Hex keeps arbitrary wire tags distinct and safe in component names and references.
        "${this}WithDiscriminator.${key.encodeToByteArray().toHexString()}.${value.encodeToByteArray().toHexString()}"
    }

private fun refPath(name: String): String = "#/components/schemas/$name"
