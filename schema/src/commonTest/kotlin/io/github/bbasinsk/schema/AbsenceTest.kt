package io.github.bbasinsk.schema

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AbsenceTest {

    @Test
    fun `optional over a default under a description fails and names the chain`() {
        val error = assertFailsWith<IllegalArgumentException> {
            Schema.string().default("x").description("d").optional()
        }
        assertEquals(
            "Cannot add .optional() to a schema that already has .default(x).description(…). " +
                "A schema can hold one .optional() or .default(): keep one.",
            error.message,
        )
    }

    @Test
    fun `a second default fails`() {
        // The direct chain does not compile, so widen the static type to reach the runtime check.
        val defaulted: Schema<String> = Schema.string().default("a")
        assertFailsWith<IllegalArgumentException> { defaulted.default("b") }
        assertFailsWith<IllegalArgumentException> { Schema.string().default("a").description("d").default("b") }
    }

    @Test
    fun `optional over a default fails when the static type hides the default`() {
        val defaulted: Schema<String> = Schema.string().default("x")
        assertFailsWith<IllegalArgumentException> { defaulted.optional() }
    }

    @Test
    fun `a second absence node fails through transform and orElse`() {
        assertFailsWith<IllegalArgumentException> {
            Schema.int().optional().transform({ it }, { it }).optional()
        }
        assertFailsWith<IllegalArgumentException> {
            Schema.int().optional().orElse(Schema.string()) { it.toIntOrNull() }.optional(omitWhenNull = true)
        }
    }

    @Test
    fun `absence reads the one node under any wrapper`() {
        val defaulted = Schema.int().default(42)
        assertEquals(Absence.Required, Schema.int().description("d").absence())
        assertEquals(Absence.Null(omitWhenNull = false), Schema.int().optional().description("d").absence())
        assertEquals(Absence.Null(omitWhenNull = true), Schema.int().optional(omitWhenNull = true).absence())
        assertEquals(Absence.Default(defaulted), defaulted.transform({ it.toString() }, { it.toInt() }).absence())
        assertEquals(Absence.Null(omitWhenNull = false), Schema.lazy { Schema.int().optional() }.absence())
    }

    @Test
    fun `absence fails when a lazy schema hides a second node`() {
        val hidden = Schema.lazy { Schema.int().default(1) }.optional()
        assertFailsWith<IllegalStateException> { hidden.absence() }
    }

    @Test
    fun `isOmittedDefault compares at the node after transforms`() {
        val tags = Schema.list(Schema.string()).optional(omitWhenNull = true)
            .transform({ it?.toSet() }, { it?.sorted() })
        assertTrue(tags.isOmittedDefault(null))
        assertFalse(tags.isOmittedDefault(setOf("a")))
        assertTrue(Schema.int().default(0).description("d").isOmittedDefault(0))
        assertFalse(Schema.int().default(0).isOmittedDefault(1))
        assertFalse(Schema.int().optional().isOmittedDefault(null))
        assertFalse(Schema.int().isOmittedDefault(0))
    }

    @Test
    fun `primitive strings fall back only when missing`() {
        assertEquals(Result.success(20), Schema.int().default(20).decodePrimitiveString(null))
        assertTrue(Schema.int().default(20).decodePrimitiveString("abc").isFailure)
        assertEquals(Result.success(null), Schema.int().optional().decodePrimitiveString(null))
        assertTrue(Schema.int().optional().decodePrimitiveString("abc").isFailure)
    }
}
