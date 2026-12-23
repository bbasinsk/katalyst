package io.github.bbasinsk.http.avro

import io.github.bbasinsk.http.BodySchema
import io.github.bbasinsk.http.ContentType
import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.avro.BinaryDeserialization.deserializeIgnoringSchemaId
import io.github.bbasinsk.schema.avro.BinarySerialization.serialize
import io.github.bbasinsk.validation.Validation
import io.github.bbasinsk.validation.mapInvalid

/** Avro binary behind a magic byte and a schema id. The id is always 1 and is ignored when reading. A null is an empty body. */
object Avro : ContentType.Encoded("avro", "binary") {
    override fun <A> encode(schema: Schema<A>, value: A): ByteArray =
        schema.serialize(1, value) ?: ByteArray(0)

    override fun <A> decode(schema: Schema<A>, bytes: ByteArray): Validation<String, A> =
        schema.deserializeIgnoringSchemaId(bytes.takeIf { it.isNotEmpty() }).mapInvalid { it.reason() }
}

fun <A> BodySchema.Companion.avro(schema: Schema.Companion.() -> Schema<A>): BodySchema<A> =
    BodySchema.Single(Schema.schema(), Avro)
