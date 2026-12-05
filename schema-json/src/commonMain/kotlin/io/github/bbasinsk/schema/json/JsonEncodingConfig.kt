package io.github.bbasinsk.schema.json

import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.isOmittedDefault

data class JsonEncodingConfig(
    val explicitNulls: Boolean = true,
    /** Leave out record fields whose value equals their `.default()`, and `null` fields under `.optional(omitWhenNull = true)`. */
    val omitDefaults: Boolean = false,
    val allowSpecialFloatingPointValues: Boolean = false,
    val printConfig: PrintConfig = PrintConfig.compact
) {
    data class PrintConfig(
        val newLine: String,
        val indent: String,
        val colon: String,
    ) {
        companion object {
            fun pretty(indent: String = "  ") = PrintConfig(newLine = "\n", indent = indent, colon = ": ")
            val compact = PrintConfig(newLine = "", indent = "", colon = ":")
        }
    }
}

/** Whether a record field holding [value] under [schema] is left out of the encoding. */
fun JsonEncodingConfig.skipsField(schema: Schema<*>, value: Any?): Boolean =
    (!explicitNulls && value == null) || (omitDefaults && schema.isOmittedDefault(value))
