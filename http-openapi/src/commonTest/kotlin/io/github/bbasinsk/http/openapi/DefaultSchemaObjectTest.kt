package io.github.bbasinsk.http.openapi

import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.default
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DefaultSchemaObjectTest {

    @Test
    fun `default field is not required and states its default`() {
        val obj = withDefault(Schema.int().default(42)).toSchemaObject()

        assertEquals(listOf("id"), obj.required)
        assertEquals(json("42"), obj.property().default)
        assertEquals(
            json("""{"type":"integer","format":"int32","default":42}"""),
            OpenApiJson.encodeToJsonElement(SchemaObject.serializer(), obj.property())
        )
    }

    @Test
    fun `default states the encoded value`() {
        assertEquals(json("\"Admin\""), withDefault(Schema.enumeration<Role>().default(Role.Admin)).toSchemaObject().property().default)
        assertEquals(
            json("""{"type":"Employee","id":7,"role":"User"}"""),
            withDefault(Human.schema.default(Employee(7, Role.User))).toSchemaObject(OutputOptions(inlineRefs = true)).property().default
        )
    }

    @Test
    fun `non-finite default is not stated`() {
        val obj = withDefault(Schema.double().default(Double.NaN)).toSchemaObject()

        assertEquals(listOf("id"), obj.required)
        assertNull(obj.property().default)
        assertNull(withDefault(Schema.list(Schema.float()).default(listOf(1f, Float.NEGATIVE_INFINITY))).toSchemaObject().property().default)
    }

    @Test
    fun `referenced default field is a bare reference`() {
        // OpenAPI 3.0 ignores keywords beside `$ref`, so the default goes unstated. The field is still not required.
        val obj = withDefault(Customer.schema.default(Customer(7, "x"))).toSchemaObject()

        assertEquals(listOf("id"), obj.required)
        assertEquals(SchemaObject(ref = "#/components/schemas/io.github.bbasinsk.http.openapi.Customer"), obj.property())
    }

    @Test
    fun `inlined record default states the record`() {
        val obj = withDefault(Customer.schema.default(Customer(7, "x"))).toSchemaObject(OutputOptions(inlineRefs = true))

        assertEquals(json("""{"id":7,"name":"x"}"""), obj.property().default)
    }

    private fun SchemaObject.property(): SchemaObject = properties!!.getValue("value")

    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)
}

// Not generic, so the record name does not depend on the field type.
data class WithDefault(val id: Int, val value: Any?)

@Suppress("UNCHECKED_CAST")
private fun withDefault(schema: Schema<*>): Schema<WithDefault> =
    Schema.record(
        Schema.field(Schema.int(), "id") { id },
        Schema.field(schema as Schema<Any?>, "value") { value },
        ::WithDefault
    )
