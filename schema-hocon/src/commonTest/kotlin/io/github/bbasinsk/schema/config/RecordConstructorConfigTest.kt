package io.github.bbasinsk.schema.config

import com.typesafe.config.ConfigFactory
import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.config.ConfigParser.parseSchema
import io.github.bbasinsk.validation.Validation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RecordConstructorConfigTest {
    private data class Percent(val value: Int) {
        init {
            require(value in 0..100) { "Percent must be in 0..100, was $value" }
        }
    }

    private data class Slug(val value: String) {
        companion object {
            fun of(value: String): Slug {
                check(value.isNotBlank()) { "Slug must not be blank" }
                return Slug(value)
            }
        }
    }

    private data class Unsupported(val value: Int) {
        init {
            if (value < 0) throw UnsupportedOperationException("negative values are not supported")
        }
    }

    private data class Scores(val items: List<Percent>)

    private val percent = Schema.record(Schema.field(Schema.int(), "value") { value }, ::Percent)
    private val slug = Schema.record(Schema.field(Schema.string(), "value") { value }, Slug::of)
    private val unsupported = Schema.record(Schema.field(Schema.int(), "value") { value }, ::Unsupported)
    private val scores = Schema.record(Schema.field(Schema.list(percent), "items") { items }, ::Scores)

    @Test
    fun `a constructor require failure is invalid at the record path`() {
        assertEquals(
            Validation.invalid(ConfigParseError.FormatError("Percent must be in 0..100, was 101", "Percent", emptyList())),
            ConfigFactory.parseString("value = 101").parseSchema(percent)
        )
    }

    @Test
    fun `a constructor require failure in a list item is invalid at the item index`() {
        assertEquals(
            Validation.invalid(
                ConfigParseError.FormatError("Percent must be in 0..100, was -1", "Percent", listOf("items", "[1]"))
            ),
            ConfigFactory.parseString("items = [{ value = 5 }, { value = -1 }]").parseSchema(scores)
        )
    }

    @Test
    fun `a constructor reference check failure is invalid`() {
        assertEquals(
            Validation.invalid(ConfigParseError.FormatError("Slug must not be blank", "Slug", emptyList())),
            ConfigFactory.parseString("value = \" \"").parseSchema(slug)
        )
    }

    @Test
    fun `a constructor that throws another exception still throws`() {
        assertFailsWith<UnsupportedOperationException> {
            ConfigFactory.parseString("value = -1").parseSchema(unsupported)
        }
    }

    @Test
    fun `valid input still decodes`() {
        assertEquals(Validation.valid(Percent(42)), ConfigFactory.parseString("value = 42").parseSchema(percent))
        assertEquals(
            Validation.valid(Scores(listOf(Percent(5), Percent(100)))),
            ConfigFactory.parseString("items = [{ value = 5 }, { value = 100 }]").parseSchema(scores)
        )
    }
}
