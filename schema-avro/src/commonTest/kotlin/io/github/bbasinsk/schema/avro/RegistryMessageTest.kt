package io.github.bbasinsk.schema.avro

import io.github.bbasinsk.schema.ObjectMetadata
import io.github.bbasinsk.schema.Record1
import io.github.bbasinsk.schema.Record2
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

    data class PersonV1(val name: String)
    data class PersonV2(val name: String, val age: Int)

    // One Avro name for both, as for one type before and after it gains a field.
    private val personV1 = Record1(
        ObjectMetadata("Person", "test"),
        Schema.field<PersonV1, String>(Schema.string(), "name") { name },
        ::PersonV1
    )
    private val personV2 = Record2(
        ObjectMetadata("Person", "test"),
        Schema.field<PersonV2, String>(Schema.string(), "name") { name },
        Schema.field<PersonV2, Int>(Schema.int().default(18), "age") { age },
        ::PersonV2
    )

    @Test
    fun `a message is a zero byte and the schema id and the plain value`() {
        assertContentEquals(id42 + personV1.serialize(PersonV1("Ada")), personV1.serializeMessage(42, PersonV1("Ada")))
    }

    @Test
    fun `the id in the message selects the schema it is read with`() {
        val schemas = mapOf(41 to personV2.toAvroSchema(), 42 to personV1.toAvroSchema())
        val message = personV1.serializeMessage(42, PersonV1("Ada"))
        assertValid(PersonV2("Ada", 18), personV2.deserializeMessage(message, schemas::getValue))
    }

    @Test
    fun `a byte array follows the id with no length`() {
        val text = Schema.byteArray().transform({ it.decodeToString() }) { it.encodeToByteArray() }
        val message = id42 + "Ada".encodeToByteArray()

        listOf("Ada" to message, "" to id42).forEach { (value, bytes) ->
            assertContentEquals(bytes, Schema.byteArray().serializeMessage(42, value.encodeToByteArray()))
            assertContentEquals(bytes, text.serializeMessage(42, value))
            assertValid(value, text.deserializeMessage(bytes) { text.toAvroSchema() })
            assertValid(value, Schema.string().deserializeMessage(bytes) { text.toAvroSchema() })
        }
    }

    @Test
    fun `a payload without the header is invalid`() {
        listOf(byteArrayOf(), byteArrayOf(0, 0, 0, 0), byteArrayOf(1, 0, 0, 0, 42, 6, 65, 100, 97)).forEach { payload ->
            assertIs<Validation.Invalid<*>>(Schema.string().deserializeMessage(payload) { Schema.string().toAvroSchema() })
        }
    }

    @Test
    fun `a null message is a null value`() {
        val optional = Schema.string().optional()
        assertNull(optional.serializeMessage(42, null))
        assertValid(null, optional.deserializeMessage(null) { error("no id to look up") })
        assertValid(42, Schema.int().default(42).deserializeMessage(null) { error("no id to look up") })
        assertIs<Validation.Invalid<*>>(Schema.string().deserializeMessage(null) { error("no id to look up") })
    }

    private fun <A> assertValid(expected: A, validation: Validation<*, A>) {
        assertEquals(expected, assertIs<Validation.Valid<A>>(validation).value)
    }
}
