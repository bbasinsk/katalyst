package io.github.bbasinsk.schema.config

import com.typesafe.config.ConfigFactory
import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.config.ConfigParser.parseSchema
import io.github.bbasinsk.schema.default
import io.github.bbasinsk.schema.optional
import io.github.bbasinsk.validation.Validation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class AbsenceConfigTest {
    private data class Port(val port: Int)
    private data class Name(val name: String?)
    private data class OptionalPort(val port: Int?)

    private val port = Schema.record(Schema.field(Schema.int().default(42), "port") { port }, ::Port)
    private val name = Schema.record(Schema.field(Schema.string().optional(), "name") { name }, ::Name)
    private val optionalPort = Schema.record(Schema.field(Schema.int().optional(), "port") { port }, ::OptionalPort)

    @Test
    fun `a missing key takes the default`() {
        assertEquals(Validation.valid(Port(42)), ConfigFactory.parseString("").parseSchema(port))
    }

    @Test
    fun `a value of the wrong type is an error and not the default`() {
        val result = ConfigFactory.parseString("port = abc").parseSchema(port)
        assertIs<Validation.Invalid<ConfigParseError>>(result)
        assertEquals(listOf(ConfigParseError.FormatError("abc", "Int", listOf("port"))), result.errors)
    }

    @Test
    fun `a missing optional key is null`() {
        assertEquals(Validation.valid(Name(null)), ConfigFactory.parseString("").parseSchema(name))
    }

    @Test
    fun `an optional value of the wrong type is an error and not null`() {
        assertIs<Validation.Invalid<ConfigParseError>>(ConfigFactory.parseString("port = abc").parseSchema(optionalPort))
    }
}
