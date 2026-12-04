package io.github.bbasinsk.http.openapi

import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.Schema.Companion.field
import io.github.bbasinsk.schema.Schema.Companion.int
import io.github.bbasinsk.schema.Schema.Companion.record
import io.github.bbasinsk.schema.Schema.Companion.string
import io.github.bbasinsk.schema.kotlin.duration
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals

class SchemaObjectTest {

    @Test
    fun `should convert record to SchemaObject`() {
        val obj = Customer.schema.toSchemaObject()

        assertEquals(
            """
            {
                "type": "object",
                "properties": {
                    "id": {
                        "type": "integer",
                        "format": "int32"
                    },
                    "name": {
                        "type": "string"
                    }
                },
                "required": [
                    "id",
                    "name"
                ]
            }
            """.trimIndent(),
            OpenApiJson.encodeToString(obj)
        )
    }

    @Test
    fun `should convert union to SchemaObject`() {
        val obj = Human.schema.toSchemaObject()

        assertEquals(
            Json.decodeFromString(
                """
                {
                  "oneOf": [
                    {
                      "${'$'}ref": "#/components/schemas/io.github.bbasinsk.http.openapi.CustomerWithDiscriminator"
                    },
                    {
                      "${'$'}ref": "#/components/schemas/io.github.bbasinsk.http.openapi.EmployeeWithDiscriminator"
                    }
                  ],
                  "discriminator": {
                    "propertyName": "type",
                    "mapping": {
                      "Customer": "#/components/schemas/io.github.bbasinsk.http.openapi.CustomerWithDiscriminator",
                      "Employee": "#/components/schemas/io.github.bbasinsk.http.openapi.EmployeeWithDiscriminator"
                    }
                  }
                }
                """.trimIndent()
            ),
            OpenApiJson.encodeToJsonElement(obj)
        )
    }

    @Test
    fun `should convert optional record to SchemaObject`() {
        val obj = OptionalRecord.schema.toSchemaObject()

        assertEquals(
            """
            {
                "type": "object",
                "properties": {
                    "id": {
                        "type": "integer",
                        "format": "int32",
                        "nullable": true
                    },
                    "name": {
                        "type": "string",
                        "nullable": true
                    }
                },
                "required": []
            }
            """.trimIndent(),
            OpenApiJson.encodeToString(obj)
        )
    }

    @Test
    fun `optional fields under description or default are not required`() {
        val schema: Schema<OptionalRecord> = record(
            field(int().optional().description("Id"), "id") { id },
            field(string().optional().default(null), "name") { name },
            ::OptionalRecord
        )
        assertEquals(emptyList(), schema.toSchemaObject().required)
    }

    @Test
    fun `defaults are not required and state the value a missing field takes`() {
        val obj = DefaultsRecord.schema.toSchemaObject()
        val properties = obj.properties!!
        val customerRef = SchemaObject(ref = properties.getValue("owner").allOf!!.single().ref)

        assertEquals(listOf("id"), obj.required)
        assertEquals(SchemaObject(type = "integer", format = "int32", default = JsonPrimitive(42)), properties["count"])
        assertEquals(SchemaObject(type = "string", nullable = true, default = JsonPrimitive("guest")), properties["nickname"])
        // Under `.optional()` the default never applies: a missing or null value decodes as null.
        assertEquals(SchemaObject(type = "string", nullable = true), properties["note"])
        // OpenAPI 3.0 ignores keywords beside `$ref`, so they sit beside an `allOf`.
        assertEquals(SchemaObject(allOf = listOf(customerRef), nullable = true), properties["manager"])
        assertEquals(
            SchemaObject(allOf = listOf(customerRef), default = buildJsonObject { put("id", 1); put("name", "Ada") }),
            properties["owner"]
        )
    }

    @Test
    fun `should convert descriptions to SchemaObject`() {
        val schema: Schema<Customer> = record(
            field(int().description("id int desc"), "id") { id },
            field(string().description("name str desc"), "name") { name },
            ::Customer
        )

        assertEquals(
            """
            {
                "type": "object",
                "properties": {
                    "id": {
                        "type": "integer",
                        "format": "int32",
                        "description": "id int desc"
                    },
                    "name": {
                        "type": "string",
                        "description": "name str desc"
                    }
                },
                "required": [
                    "id",
                    "name"
                ]
            }
            """.trimIndent(),
            OpenApiJson.encodeToString(schema.toSchemaObject())
        )
    }

    @Test
    fun `format metadata does not erase duration descriptions`() {
        assertEquals(
            SchemaObject(type = "string", nullable = true, description = "ISO duration"),
            Schema.duration().description("ISO duration").optional().toSchemaObject()
        )
    }

    @Test
    fun `later descriptions override wrapped descriptions`() {
        assertEquals(
            SchemaObject(type = "string", nullable = true, description = "Updated duration"),
            Schema.duration().description("Original duration")
                .optional().description("Updated duration").toSchemaObject()
        )
    }
}

data class DefaultsRecord(
    val id: Int,
    val count: Int,
    val nickname: String?,
    val note: String?,
    val manager: Customer?,
    val owner: Customer,
) {
    companion object {
        val schema: Schema<DefaultsRecord> = with(Schema.Companion) {
            record(
                field(int(), "id") { id },
                field(int().default(42), "count") { count },
                field(string().optional().default("guest"), "nickname") { nickname },
                field(string().default("unused").optional(), "note") { note },
                field(Customer.schema.optional(), "manager") { manager },
                field(Customer.schema.default(Customer(1, "Ada")), "owner") { owner },
                ::DefaultsRecord
            )
        }
    }
}

data class OptionalRecord(
    val id: Int?,
    val name: String?
) {
    companion object {
        val schema: Schema<OptionalRecord> = with(Schema.Companion) {
            record(
                field(int().optional(), "id") { id },
                field(string().optional(), "name") { name },
                ::OptionalRecord
            )
        }
    }
}
