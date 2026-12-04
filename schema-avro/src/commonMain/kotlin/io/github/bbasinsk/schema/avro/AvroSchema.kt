package io.github.bbasinsk.schema.avro

import io.github.bbasinsk.schema.Field
import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.Schema.Primitive
import io.github.bbasinsk.schema.avro.BinarySerialization.encode
import org.apache.avro.AvroTypeException
import org.apache.avro.JsonProperties
import org.apache.avro.generic.GenericData
import java.nio.ByteBuffer
import org.apache.avro.Schema as AvroSchema
import org.apache.avro.Schema.Field as AvroField
import org.apache.avro.Schema.Type as AvroType

fun Schema<*>.toAvroSchema(): AvroSchema =
    when (this) {
        is Schema.Empty -> AvroSchema.create(AvroType.NULL)
        // Schema definition error: Dynamic has no Avro representation, so fail at schema creation time
        is Schema.Dynamic -> error("Schema.Dynamic is not supported in Avro")
        is Schema.Bytes -> AvroSchema.create(AvroType.BYTES)
        is Schema.Lazy -> schema().toAvroSchema()
        is Schema.Metadata -> schema.toAvroSchema()
        is Schema.Default -> schema.toAvroSchema().ledBy(encodedDefault())
        is Schema.OrElse<*, *> -> preferred.toAvroSchema()
        is Primitive -> when (this) {
            is Primitive.Boolean -> AvroSchema.create(AvroType.BOOLEAN)
            is Primitive.Double -> AvroSchema.create(AvroType.DOUBLE)
            is Primitive.Float -> AvroSchema.create(AvroType.FLOAT)
            is Primitive.Int -> AvroSchema.create(AvroType.INT)
            is Primitive.Long -> AvroSchema.create(AvroType.LONG)
            is Primitive.String -> AvroSchema.create(AvroType.STRING)
            is Primitive.Enumeration<*> ->
                AvroSchema.createEnum(metadata.name, null, metadata.namespace, values.map { it.toString() })
        }

        is Schema.Transform<*, *> -> this.schema.toAvroSchema()

        is Schema.Optional<*> ->
            AvroSchema.createUnion(listOf(AvroSchema.create(AvroType.NULL), schema.toAvroSchema()))

        is Schema.StringMap<*> ->
            AvroSchema.createMap(valueSchema.toAvroSchema())

        is Schema.Collection<*> ->
            AvroSchema.createArray(itemSchema.toAvroSchema())

        is Schema.Union<*> ->
            AvroSchema.createUnion(unsafeCases.map { it.schema.toAvroSchema() })

        is Schema.Record<*> ->
            AvroSchema.createRecord(
                /* name = */ metadata.name,
                /* doc = */ null,
                /* namespace = */ metadata.namespace,
                /* isError = */ false,
                /* fields = */ this.unsafeFields.map { it.toAvroField() }
            )
    }

private fun Field<*, *>.toAvroField(): AvroField {
    val type = schema.toAvroSchema()
    return try {
        AvroField(name, type, null, schema.avroFieldDefault())
    } catch (_: AvroTypeException) {
        // Avro checks a union nested in a default against its first branch only, so a default such as a record
        // whose optional field holds a value has no Avro form. Such a field has no default.
        AvroField(name, type, null, null)
    }
}

/**
 * The value an Avro reader fills in when the writer's schema lacks the field, in [AvroField]'s convention:
 * `null` for no default, [JsonProperties.NULL_VALUE] for a `null` default. The outermost `.default()` or
 * `.optional()` under the field's wrappers decides it, as it does when decoding.
 */
private fun Schema<*>.avroFieldDefault(): Any? =
    when (this) {
        is Schema.Default -> encodedDefault().toAvroDefault()
        is Schema.Optional<*> -> JsonProperties.NULL_VALUE
        is Schema.Metadata -> schema.avroFieldDefault()
        is Schema.Lazy -> schema().avroFieldDefault()
        is Schema.Transform<*, *> -> schema.avroFieldDefault()
        is Schema.OrElse<*, *> -> preferred.avroFieldDefault()
        is Schema.Empty, is Schema.Dynamic, is Schema.Bytes, is Primitive,
        is Schema.Union, is Schema.Record, is Schema.Collection<*>, is Schema.StringMap<*> -> null
    }

@Suppress("UNCHECKED_CAST") // A Default's value always has its inner schema's type
private fun Schema.Default<*>.encodedDefault(): Any? = (schema as Schema<Any?>).encode(default)

/** Avro checks a field default against a union's first branch, so the branch that holds [datum] moves first. */
private fun AvroSchema.ledBy(datum: Any?): AvroSchema {
    if (type != AvroType.UNION) return this
    val branch = GenericData.get().resolveUnion(this, datum)
    return AvroSchema.createUnion(listOf(types[branch]) + types.filterIndexed { index, _ -> index != branch })
}

/** Converts an encoded datum to the JSON-like value [AvroField] takes as a default. */
private fun Any?.toAvroDefault(): Any =
    when (this) {
        null -> JsonProperties.NULL_VALUE
        is GenericData.Record -> schema.fields.associate { it.name() to get(it.pos()).toAvroDefault() }
        is GenericData.EnumSymbol -> toString()
        is ByteBuffer -> array()
        is Collection<*> -> map { it.toAvroDefault() }
        is Map<*, *> -> entries.associate { (key, value) -> key.toString() to value.toAvroDefault() }
        else -> this
    }
