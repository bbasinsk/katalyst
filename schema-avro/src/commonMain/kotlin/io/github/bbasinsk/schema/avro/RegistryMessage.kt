package io.github.bbasinsk.schema.avro

import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.avro.BinaryDeserialization.deserialize
import io.github.bbasinsk.schema.avro.BinarySerialization.serialize
import io.github.bbasinsk.validation.Validation
import io.github.bbasinsk.validation.Validation.Companion.invalid
import org.apache.avro.Schema.Type
import org.apache.avro.io.DecoderFactory
import org.apache.avro.io.EncoderFactory
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import org.apache.avro.Schema as AvroSchema

/**
 * A Kafka message in Confluent's Schema Registry format: a zero byte, the 4-byte id of the writer's schema, then the
 * value as [BinarySerialization] writes it. A null value is a null message, which Kafka reads as a delete.
 *
 * Confluent leaves out Avro's length when the whole value is a byte array, so those bytes follow the id directly.
 */
object RegistryMessage {
    private const val MAGIC_BYTE: Byte = 0
    private const val HEADER_SIZE = 1 + Int.SIZE_BYTES

    fun <A> Schema<A>.serializeMessage(schemaId: Int, value: A): ByteArray? {
        if (value == null) return null
        val avro = serialize(value)
        val body = if (toAvroSchema().type == Type.BYTES) withoutLength(avro) else avro
        return ByteBuffer.allocate(HEADER_SIZE + body.size).put(MAGIC_BYTE).putInt(schemaId).put(body).array()
    }

    /** [writerSchema] looks up the schema for the id in the message. What it throws is not caught. */
    fun <A> Schema<A>.deserializeMessage(
        message: ByteArray?,
        writerSchema: (Int) -> AvroSchema
    ): Validation<DeserializationError, A> {
        if (message == null) return BinaryDeserialization.run { decode(null) }

        if (message.size < HEADER_SIZE) {
            return invalid(DeserializationError.InvalidField("Expected a magic byte and a schema id, found ${message.size} bytes"))
        }

        val header = ByteBuffer.wrap(message)
        if (header.get() != MAGIC_BYTE) {
            return invalid(DeserializationError.InvalidField("Unknown magic byte!"))
        }

        val writer = writerSchema(header.int)
        val body = message.copyOfRange(HEADER_SIZE, message.size)
        return deserialize(if (writer.type == Type.BYTES) withLength(body) else body, writer)
    }

    private fun withoutLength(avro: ByteArray): ByteArray =
        DecoderFactory.get().binaryDecoder(avro, null).readBytes(null).array()

    private fun withLength(bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out ->
            EncoderFactory.get().directBinaryEncoder(out, null).writeBytes(bytes)
        }.toByteArray()
}
