package io.github.bbasinsk.http.openapi

import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.Schema.Companion.field
import io.github.bbasinsk.schema.Schema.Companion.int
import io.github.bbasinsk.schema.Schema.Companion.record
import io.github.bbasinsk.schema.Schema.Companion.string
import io.github.bbasinsk.schema.default
import io.github.bbasinsk.schema.kotlin.duration
import io.github.bbasinsk.schema.optional
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToJsonElement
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
                  "type": "object",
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
    fun `inline optional union is a nullable object`() {
        val obj = Human.schema.optional().toSchemaObject(OutputOptions(inlineRefs = true))

        assertEquals("object", obj.type)
        assertEquals(true, obj.nullable)
        assertEquals(2, obj.oneOf?.size)
        assertEquals("type", obj.discriminator?.propertyName)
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
    fun `optional fields under description or omitWhenNull are not required`() {
        val schema: Schema<OptionalRecord> = record(
            field(int().optional().description("Id"), "id") { id },
            field(string().optional(omitWhenNull = true), "name") { name },
            ::OptionalRecord
        )
        assertEquals(emptyList(), schema.toSchemaObject().required)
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
