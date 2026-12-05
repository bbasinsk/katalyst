package io.github.bbasinsk.schema

/**
 * What a schema means when its value is missing.
 *
 * A schema holds at most one [Schema.Optional] or [Schema.Default] node, under any [Schema.Metadata], [Schema.Lazy],
 * [Schema.Transform], or [Schema.OrElse]. Formats and generators read this instead of matching those nodes, so no
 * format needs its own rule for which of two wrappers wins.
 */
sealed interface Absence {
    /** A missing value is an error. */
    data object Required : Absence

    /** A missing value is `null`. With [omitWhenNull], `omitDefaults` leaves a `null` value out. */
    data class Null(val omitWhenNull: Boolean) : Absence

    /** A missing value is [node]'s default. */
    data class Default(val node: Schema.Default<*>) : Absence
}

/**
 * The absence rule of this schema's one [Schema.Optional] or [Schema.Default] node. [Schema.empty] is always `null`.
 *
 * @throws IllegalStateException when a [Schema.Lazy] hides a second node, which construction cannot check without
 * forcing it.
 */
fun Schema<*>.absence(): Absence {
    val chain = chain(throughLazy = true)
    val nodes = chain.filter { it.isAbsenceNode() }.take(2).toList()
    check(nodes.size < 2) {
        "${nodes[1].describe()} sits under ${nodes[0].describe()}. A schema can hold one .optional() or .default()."
    }
    return when (val node = nodes.firstOrNull() ?: chain.last()) {
        is Schema.Optional<*> -> Absence.Null(node.omitWhenNull)
        is Schema.Default<*> -> Absence.Default(node)
        is Schema.Empty -> Absence.Null(omitWhenNull = false)
        else -> Absence.Required
    }
}

/**
 * Whether `JsonEncodingConfig.omitDefaults` leaves [value] out: it equals the default of a `.default()`, or it is `null`
 * under `.optional(omitWhenNull = true)`. Transforms encode [value] first, so it is compared at the node.
 */
fun Schema<*>.isOmittedDefault(value: Any?): Boolean {
    // Saves running transform encoders for fields that have no node.
    if (absence() == Absence.Required) return false
    var schema: Schema<*> = this
    var current = value
    while (true) {
        schema = when (schema) {
            is Schema.Optional<*> -> return current == null && schema.omitWhenNull
            is Schema.Default<*> -> return current == schema.default
            is Schema.Transform<*, *> -> {
                @Suppress("UNCHECKED_CAST")
                current = (schema.encode as (Any?) -> Any?)(current)
                schema.schema
            }
            else -> schema.wrapped(throughLazy = true) ?: return false
        }
    }
}

/** Fails when this schema already holds an absence node, which [adding] would stack on. Does not force [Schema.Lazy]. */
internal fun Schema<*>.requireNoAbsenceNode(adding: Schema<*>) {
    val chain = chain(throughLazy = false).toList()
    val index = chain.indexOfFirst { it.isAbsenceNode() }
    require(index < 0) {
        val path = chain.take(index + 1).reversed().joinToString("") { it.describe() }
        "Cannot add ${adding.describe()} to a schema that already has $path. A schema can hold one .optional() or .default(): keep one."
    }
}

private fun Schema<*>.isAbsenceNode(): Boolean = this is Schema.Optional<*> || this is Schema.Default<*>

private fun Schema<*>.chain(throughLazy: Boolean): Sequence<Schema<*>> =
    generateSequence(this) { it.wrapped(throughLazy) }

private fun Schema<*>.wrapped(throughLazy: Boolean): Schema<*>? = when (this) {
    is Schema.Metadata -> schema
    is Schema.Lazy -> if (throughLazy) schema() else null
    is Schema.Transform<*, *> -> schema
    is Schema.OrElse<*, *> -> preferred
    is Schema.Optional<*> -> schema
    is Schema.Default<*> -> schema
    else -> null
}

private fun Schema<*>.describe(): String = when (this) {
    is Schema.Optional<*> -> if (omitWhenNull) ".optional(omitWhenNull = true)" else ".optional()"
    is Schema.Default<*> -> ".default($default)"
    is Schema.Metadata -> if (metadata.description != null) ".description(…)" else ".format(…)"
    is Schema.Transform<*, *> -> ".transform(…)"
    is Schema.OrElse<*, *> -> ".orElse(…)"
    is Schema.Lazy -> "lazy { … }"
    else -> "schema"
}
