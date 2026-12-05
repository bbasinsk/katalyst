package io.github.bbasinsk.schema.avro

import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.avro.BinaryDeserialization.deserialize
import io.github.bbasinsk.schema.avro.BinaryDeserialization.deserializeIgnoringSchemaId
import io.github.bbasinsk.schema.avro.BinarySerialization.serialize
import io.github.bbasinsk.schema.default
import io.github.bbasinsk.schema.optional
import io.github.bbasinsk.validation.Validation
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.apache.avro.generic.GenericData
import org.apache.avro.generic.GenericDatumWriter
import org.apache.avro.io.EncoderFactory
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class AvroDefaultTest {

    @Test
    fun `default states its value`() {
        assertEquals(json("42"), withField(Schema.int().default(42)).fieldDefault())
        assertEquals(json("\"MANAGER\""), withField(Schema.enumeration<Role>().default(Role.MANAGER)).fieldDefault())
        assertEquals(
            json("""{"id":7,"email":null}"""),
            withField(Schema.customer().default(Customer(7, null))).fieldDefault()
        )
    }

    @Test
    fun `reader with a default fills in data written before the field existed`() {
        val schema = withField(Schema.int().default(42))
        assertValid(Versioned(1, 42), schema.deserialize(writtenWithoutField()) { withoutField })
    }

    @Test
    fun `union default on the first case is stated and read back as that case`() {
        val schema = withField(Schema.list(Schema.person()).default(listOf(Customer(7, null))))
        assertEquals(json("""[{"id":7,"email":null}]"""), schema.fieldDefault())
        assertValid(Versioned(1, listOf(Customer(7, null))), schema.deserialize(writtenWithoutField()) { withoutField })
    }

    @Test
    fun `default Avro would read as another union branch is not stated`() {
        // Avro fills in every union in a default with its first branch, which would read Employee as Customer.
        assertNull(withField(Schema.list(Schema.person()).default(listOf(Employee(7, Role.MANAGER)))).fieldDefault())
        assertNull(withField(Schema.person().default(Employee(7, Role.MANAGER))).fieldDefault())
        assertNull(withField(Schema.customer().default(Customer(7, "a@b.c"))).fieldDefault())
    }

    @Test
    fun `non-finite default is not stated`() {
        assertNull(withField(Schema.double().default(Double.NaN)).fieldDefault())
        assertNull(withField(Schema.float().default(Float.POSITIVE_INFINITY)).fieldDefault())
    }

    @Test
    fun `stating a default changes no field type`() {
        // Field types and union branch order as before defaults were stated. Bytes written earlier depend on them.
        val shapes: List<Pair<Schema<*>, Schema<*>>> = listOf(
            Schema.string().default("x") to Schema.string(),
            Schema.double().default(Double.NaN) to Schema.double(),
            Schema.person().default(Customer(7, null)) to Schema.person(),
            Schema.person().default(Employee(7, Role.MANAGER)) to Schema.person(),
            Schema.list(Schema.person()).default(listOf(Employee(7, Role.MANAGER))) to Schema.list(Schema.person()),
            Schema.customer().default(Customer(7, null)) to Schema.customer(),
        )
        shapes.forEach { (shape, previous) ->
            assertEquals(previous.toAvroSchema(), withField(shape).toAvroSchema().getField("value").schema(), "type of $shape")
        }
    }

    @Test
    fun `values written by the previous schema read back unchanged`() {
        assertRoundTrip(Schema.string().default("x"), "actual")
        assertRoundTrip(Schema.person().default(Customer(7, null)), Employee(1, Role.DEVELOPER))
        assertRoundTrip(Schema.person().default(Employee(7, Role.MANAGER)), Customer(1, "actual"))
        assertRoundTrip(Schema.list(Schema.person()).default(listOf(Customer(7, null))), listOf(Employee(1, Role.DEVELOPER)))
    }

    @Test
    fun `optional field keeps its null default`() {
        assertEquals(json("null"), withField(Schema.string().optional()).fieldDefault())
    }

    // The writer schema equals the reader's, as for deserializeIgnoringSchemaId, so this reads with the types the
    // previous release wrote, which `stating a default changes no field type` pins.
    private fun <A> assertRoundTrip(schema: Schema<A>, value: A) {
        val versioned = withField(schema)
        assertValid(Versioned(1, value), versioned.deserializeIgnoringSchemaId(versioned.serialize(1, Versioned(1, value))))
    }

    private val withoutField: org.apache.avro.Schema =
        org.apache.avro.Schema.Parser().parse(
            """
                {
                    "type":"record",
                    "name":"Versioned",
                    "namespace":"io.github.bbasinsk.schema.avro",
                    "fields":[{"name":"id","type":"int"}]
                }
            """.trimIndent()
        )

    private fun writtenWithoutField(): ByteArray =
        ByteArrayOutputStream().use { out ->
            out.write(ByteAllocation.MAGIC_BYTE.toInt())
            out.write(ByteBuffer.allocate(ByteAllocation.ID_SIZE).putInt(1).array())
            val encoder = EncoderFactory.get().binaryEncoder(out, null)
            GenericDatumWriter<Any>(withoutField).write(GenericData.Record(withoutField).apply { put("id", 1) }, encoder)
            encoder.flush()
            out.toByteArray()
        }

    // Avro's parser rejects a default that does not match its field type, as a schema registry would.
    private fun Schema<*>.field(): JsonObject =
        Json.parseToJsonElement(org.apache.avro.Schema.Parser().parse(toAvroSchema().toString()).toString()).jsonObject.getValue("fields").jsonArray[1].jsonObject

    private fun Schema<*>.fieldDefault(): JsonElement? = field()["default"]

    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun <A> assertValid(expected: A, validation: Validation<*, A>) {
        assertEquals(expected, assertIs<Validation.Valid<A>>(validation).value)
    }
}

// Not generic, so the record keeps one Avro name across tests, as a field added to an existing record does.
data class Versioned(val id: Int, val value: Any?)

@Suppress("UNCHECKED_CAST")
private fun withField(schema: Schema<*>): Schema<Versioned> =
    Schema.record(
        Schema.field(Schema.int(), "id") { id },
        Schema.field(schema as Schema<Any?>, "value") { value },
        ::Versioned
    )
