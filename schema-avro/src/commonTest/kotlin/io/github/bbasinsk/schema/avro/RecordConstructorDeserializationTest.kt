package io.github.bbasinsk.schema.avro

import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.avro.BinaryDeserialization.deserialize
import io.github.bbasinsk.schema.avro.BinarySerialization.serialize
import io.github.bbasinsk.validation.Validation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RecordConstructorDeserializationTest {
    data class Raw(val value: Int)

    data class Percent(val value: Int) {
        init {
            require(value in 0..100) { "Percent must be in 0..100, was $value" }
        }
    }

    data class Small(val value: Int) {
        companion object {
            fun of(value: Int): Small {
                check(value < 10) { "Small must be under 10, was $value" }
                return Small(value)
            }
        }
    }

    data class Unsupported(val value: Int) {
        init {
            if (value < 0) throw UnsupportedOperationException("negative values are not supported")
        }
    }

    private val raw = Schema.record(Schema.field(Schema.int(), "value") { value }, ::Raw)
    private val percent = Schema.record(Schema.field(Schema.int(), "value") { value }, ::Percent)
    private val small = Schema.record(Schema.field(Schema.int(), "value") { value }, Small::of)
    private val unsupported = Schema.record(Schema.field(Schema.int(), "value") { value }, ::Unsupported)

    private fun <A> Schema<A>.deserializeRaw(value: Int): Validation<DeserializationError, A> =
        deserialize(raw.serialize(1, Raw(value))) { toAvroSchema() }

    @Test
    fun `a constructor require failure is invalid`() {
        assertEquals(
            Validation.invalid(DeserializationError.InvalidField("Unable to construct Percent: Percent must be in 0..100, was 101")),
            percent.deserializeRaw(101)
        )
    }

    @Test
    fun `a constructor reference check failure is invalid`() {
        assertEquals(
            Validation.invalid(DeserializationError.InvalidField("Unable to construct Small: Small must be under 10, was 12")),
            small.deserializeRaw(12)
        )
    }

    @Test
    fun `a constructor that throws another exception still throws`() {
        assertFailsWith<UnsupportedOperationException> { unsupported.deserializeRaw(-1) }
    }

    @Test
    fun `valid input still decodes`() {
        assertEquals(Validation.valid(Percent(42)), percent.deserializeRaw(42))
        assertEquals(Validation.valid(Small(3)), small.deserializeRaw(3))
    }
}
