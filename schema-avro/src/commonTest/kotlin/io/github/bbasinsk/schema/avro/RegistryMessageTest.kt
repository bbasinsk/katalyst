package io.github.bbasinsk.schema.avro

import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.avro.BinarySerialization.serialize
import io.github.bbasinsk.schema.avro.RegistryMessage.deserializeMessage
import io.github.bbasinsk.schema.avro.RegistryMessage.serializeMessage
import io.github.bbasinsk.schema.default
import io.github.bbasinsk.schema.optional
import io.github.bbasinsk.schema.transform
import io.github.bbasinsk.validation.Validation
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class RegistryMessageTest {
    private val id42 = byteArrayOf(0, 0, 0, 0, 42)

    @Test
    fun `a message is a zero byte and the schema id and the plain value`() {
        val value = RecordSmall(1L, "Ada")
        assertContentEquals(id42 + Schema.recordSmall().serialize(value), Schema.recordSmall().serializeMessage(42, value))
    }

    @Test
    fun `the id in the message selects the schema it is read with`() {
        // Avro reads a float as a double, but only when it knows that a float was written.
        val schemas = mapOf(41 to Schema.double().toAvroSchema(), 42 to Schema.float().toAvroSchema())
        assertValid(1.5, Schema.double().deserializeMessage(Schema.float().serializeMessage(42, 1.5f), schemas::getValue))
    }

    @Test
    fun `a byte array follows the id with no length`() {
        val text = Schema.byteArray().transform({ it.decodeToString() }) { it.encodeToByteArray() }

        // Past 63 bytes, Avro's own length would take two bytes.
        listOf("", "Ada", "a".repeat(64)).forEach { value ->
            val bytes = id42 + value.encodeToByteArray()
            assertContentEquals(bytes, Schema.byteArray().serializeMessage(42, value.encodeToByteArray()))
            assertContentEquals(bytes, text.serializeMessage(42, value))
            assertValid(value, text.deserializeMessage(bytes) { text.toAvroSchema() })
            assertValid(value, Schema.string().deserializeMessage(bytes) { text.toAvroSchema() })
        }
    }

    @Test
    fun `a payload without the header is invalid`() {
        mapOf(
            byteArrayOf() to "Expected a magic byte and a schema id, found 0 bytes",
            byteArrayOf(0, 0, 0, 0) to "Expected a magic byte and a schema id, found 4 bytes",
            byteArrayOf(1, 0, 0, 0, 42, 6, 65, 100, 97) to "Unknown magic byte!",
        ).forEach { (payload, reason) ->
            assertEquals(
                Validation.invalid(DeserializationError.InvalidField(reason)),
                Schema.string().deserializeMessage(payload) { error("no id to look up") }
            )
        }
    }

    @Test
    fun `a null message is null for every schema`() {
        listOf(Schema.recordSmall(), Schema.string().optional(), Schema.int().default(42)).forEach { schema ->
            assertNull(schema.serializeMessage(42, null))
            assertValid(null, schema.deserializeMessage(null) { error("no id to look up") })
        }
    }

    private fun <A> assertValid(expected: A, validation: Validation<*, A>) {
        assertEquals(expected, assertIs<Validation.Valid<A>>(validation).value)
    }
}
