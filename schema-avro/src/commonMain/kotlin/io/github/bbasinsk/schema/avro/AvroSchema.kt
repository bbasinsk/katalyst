package io.github.bbasinsk.schema.avro

import io.github.bbasinsk.schema.Field
import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.Schema.Primitive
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
    // Avro accepts a null default only on a union led by null, which `.optional()` renders and a union can too.
    // TODO(COOK-1702): read `absence()` here once `.default()` values are stated.
    val nullable = type.type == AvroType.UNION && type.types.first().type == AvroType.NULL
    return AvroField(name, type, null, if (nullable) AvroField.NULL_DEFAULT_VALUE else null)
}
