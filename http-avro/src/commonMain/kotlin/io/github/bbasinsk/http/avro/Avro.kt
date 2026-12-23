package io.github.bbasinsk.http.avro

import io.github.bbasinsk.http.BodySchema
import io.github.bbasinsk.http.ContentType
import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.avro.BinaryDeserialization.deserialize
import io.github.bbasinsk.schema.avro.BinarySerialization.serialize
import io.github.bbasinsk.validation.Validation
import io.github.bbasinsk.validation.mapInvalid

/** Plain Avro binary. The body does not name its schema, so both sides must have the same one. */
object Avro : ContentType.Encoded("avro", "binary") {
    override fun <A> encode(schema: Schema<A>, value: A): ByteArray =
        schema.serialize(value)

    override fun <A> decode(schema: Schema<A>, bytes: ByteArray): Validation<String, A> =
        schema.deserialize(bytes).mapInvalid { it.reason() }
}

fun <A> BodySchema.Companion.avro(schema: Schema.Companion.() -> Schema<A>): BodySchema<A> =
    BodySchema.Single(Schema.schema(), Avro)
