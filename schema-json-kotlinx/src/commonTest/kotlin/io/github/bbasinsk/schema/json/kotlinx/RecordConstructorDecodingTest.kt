package io.github.bbasinsk.schema.json.kotlinx

import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.json.InvalidJson
import io.github.bbasinsk.schema.json.Segment
import io.github.bbasinsk.validation.Validation
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RecordConstructorDecodingTest {
    data class Percent(val value: Int) {
        init {
            require(value in 0..100) { "Percent must be in 0..100, was $value" }
        }
    }

    data class Slug(val value: String) {
        companion object {
            fun of(value: String): Slug {
                check(value.isNotBlank()) { "Slug must not be blank" }
                return Slug(value)
            }
        }
    }

    data class Unsupported(val value: Int) {
        init {
            if (value < 0) throw UnsupportedOperationException("negative values are not supported")
        }
    }

    data class Scores(val items: List<Percent>)

    private val percent = Schema.record(Schema.field(Schema.int(), "value") { value }, ::Percent)
    private val slug = Schema.record(Schema.field(Schema.string(), "value") { value }, Slug::of)
    private val unsupported = Schema.record(Schema.field(Schema.int(), "value") { value }, ::Unsupported)
    private val scores = Schema.record(Schema.field(Schema.list(percent), "items") { items }, ::Scores)

    @Test
    fun `a constructor require failure is invalid at the record path`() {
        assertEquals(
            Validation.invalid(InvalidJson.FieldError("Percent", "\"Percent must be in 0..100, was 101\"", emptyList())),
            percent.decodeFromJsonString("""{"value": 101}""", Json.Default)
        )
    }

    @Test
    fun `a constructor require failure in a list item is invalid at the item index`() {
        assertEquals(
            Validation.invalid(
                InvalidJson.FieldError(
                    "Percent",
                    "\"Percent must be in 0..100, was -1\"",
                    listOf(Segment.Field("items"), Segment.Index(1))
                )
            ),
            scores.decodeFromJsonString("""{"items": [{"value": 5}, {"value": -1}]}""", Json.Default)
        )
    }

    @Test
    fun `a constructor reference check failure is invalid`() {
        assertEquals(
            Validation.invalid(InvalidJson.FieldError("Slug", "\"Slug must not be blank\"", emptyList())),
            slug.decodeFromJsonString("""{"value": " "}""", Json.Default)
        )
    }

    @Test
    fun `a constructor that throws another exception still throws`() {
        assertFailsWith<UnsupportedOperationException> {
            unsupported.decodeFromJsonString("""{"value": -1}""", Json.Default)
        }
    }

    @Test
    fun `valid input still decodes`() {
        assertEquals(Validation.valid(Percent(42)), percent.decodeFromJsonString("""{"value": 42}""", Json.Default))
        assertEquals(Validation.valid(Slug("katalyst")), slug.decodeFromJsonString("""{"value": "katalyst"}""", Json.Default))
        assertEquals(
            Validation.valid(Scores(listOf(Percent(5), Percent(100)))),
            scores.decodeFromJsonString("""{"items": [{"value": 5}, {"value": 100}]}""", Json.Default)
        )
    }
}
