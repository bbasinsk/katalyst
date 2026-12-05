package io.github.bbasinsk.schema.avro

import io.github.bbasinsk.schema.Absence
import io.github.bbasinsk.schema.Case
import io.github.bbasinsk.schema.Field
import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.Schema.Primitive
import io.github.bbasinsk.schema.absence
import org.apache.avro.JsonProperties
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
        is Schema.Default -> schema.toAvroSchema()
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
    val default = when (val absence = schema.absence()) {
        is Absence.Default -> absence.node.let { it.schema.avroDatum(it.default) }
        // Avro accepts a null default only on a union led by null, which `.optional()` renders and a union led by an
        // `empty()` case can too.
        Absence.Null, Absence.Required ->
            AvroField.NULL_DEFAULT_VALUE.takeIf { type.type == AvroType.UNION && type.types.first().type == AvroType.NULL }
    }
    return AvroField(name, type, null, default)
}

/**
 * [value] as the Java value Avro reads a field default from, or `null` when Avro cannot read it back unchanged.
 *
 * Avro fills in a union default with the union's first branch, at any depth. Branch order is part of the bytes already
 * written, so it never changes for a default: a default that needs another branch is left out.
 */
@Suppress("UNCHECKED_CAST") // Due to type erasure
private fun Schema<*>.avroDatum(value: Any?): Any? =
    when (this) {
        is Schema.Empty -> JsonProperties.NULL_VALUE
        is Schema.Dynamic -> null
        is Schema.Bytes -> value as ByteArray
        is Schema.Lazy -> schema().avroDatum(value)
        is Schema.Metadata -> schema.avroDatum(value)
        is Schema.Default -> schema.avroDatum(value)
        is Schema.OrElse<*, *> -> preferred.avroDatum(value)
        is Schema.Transform<*, *> -> schema.avroDatum((this as Schema.Transform<Any?, Any?>).encode(value))
        // Rendered as ["null", …], so only null is on the first branch.
        is Schema.Optional<*> -> if (value == null) JsonProperties.NULL_VALUE else null
        is Primitive -> when (this) {
            is Primitive.Double -> (value as Double).takeIf { it.isFinite() }
            is Primitive.Float -> (value as Float).takeIf { it.isFinite() }
            is Primitive.Enumeration<*> -> value.toString()
            is Primitive.Boolean, is Primitive.Int, is Primitive.Long, is Primitive.String -> value
        }

        is Schema.Collection<*> ->
            (value as List<Any?>).map { itemSchema.avroDatum(it) ?: return null }

        is Schema.StringMap<*> ->
            (value as Map<String, Any?>).mapValues { (_, item) -> valueSchema.avroDatum(item) ?: return null }

        // Encoding writes the first case that matches, so the value is on the first branch only if that case matches.
        is Schema.Union<*> -> (unsafeCases.first() as Case<Any?, Any?>).let { case ->
            case.deconstruct(value)?.let { case.schema.avroDatum(it) }
        }

        is Schema.Record<*> ->
            unsafeFields.associate { field ->
                (field as Field<Any?, Any?>).let { it.name to (it.schema.avroDatum(it.extract(value)) ?: return null) }
            }
    }
