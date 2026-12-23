package io.github.bbasinsk.schema.avro

import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.schema.avro.BinarySerialization.serialize
import io.github.bbasinsk.schema.optional
import org.apache.avro.io.EncoderFactory
import org.junit.Test
import java.io.ByteArrayOutputStream
import kotlin.test.assertContentEquals

class BinarySerializationTest {
    // https://avro.apache.org/docs/1.10.2/spec.pdf

    @Test
    fun `empty is no bytes`() {
        assertContentEquals(byteArrayOf(), Schema.empty().serialize(null))
    }

    @Test
    fun `null is encoded as the position of null in the union`() {
        assertContentEquals(byteArrayOf(0), Schema.string().optional().serialize(null))
    }

    @Test
    fun `boolean is encoded as 0 or 1`() {
        assertContentEquals(byteArrayOf(0), Schema.boolean().serialize(false))
        assertContentEquals(byteArrayOf(1), Schema.boolean().serialize(true))
    }

    @Test
    fun `bytes are encoded as length followed by the bytes`() {
        val bytes = "hello world".toByteArray()
        assertContentEquals(bytes.size.toLong().toVariableLengthBytes() + bytes, Schema.byteArray().serialize(bytes))
    }

    @Test
    fun `int and long are encoded using variable length zigzag`() {
        val int = 123
        val long = 321L

        assertContentEquals(int.toLong().toVariableLengthBytes(), Schema.int().serialize(int))
        assertContentEquals(long.toVariableLengthBytes(), Schema.long().serialize(long))
    }

    @Test
    fun `string is encoded as length followed by utf encoded character data`() {
        val str = "hello world"
        val bytes = str.toByteArray(Charsets.UTF_8)
        val size = bytes.size.toLong().toVariableLengthBytes()
        assertContentEquals(size + bytes, Schema.string().serialize(str))
    }

    @Test
    fun `record is encoded in the order of the fields`() {
        val record = RecordSmall(123L, "Hello")
        val bytes = record.a.toVariableLengthBytes() + record.b.toEncodedUtf8Bytes()
        assertContentEquals(bytes, Schema.recordSmall().serialize(record))
    }

    @Test
    fun `enum is encoded using the ordinal location`() {
        val value = Role.DEVELOPER
        val bytes = value.ordinal.toLong().toVariableLengthBytes()
        assertContentEquals(bytes, Schema.enumeration<Role>().serialize(value))
    }

    @Test
    fun `unions are encoded using the ordinal position of the case`() {
        val schema = Schema.unionSimple()
        val first = UnionSimple.First(123L)
        val second = UnionSimple.Second("Hello")

        val expectedFirst = 0L.toVariableLengthBytes() + first.data.toVariableLengthBytes()
        val expectedSecond = 1L.toVariableLengthBytes() + second.data.toEncodedUtf8Bytes()
        assertContentEquals(expectedFirst, schema.serialize(first))
        assertContentEquals(expectedSecond, schema.serialize(second))
    }

    @Test
    fun `arrays are encoded using size + contents + 0 ending`() {
        val schema = Schema.list(Schema.long())
        val array = listOf(1L, 2L, 3L)
        val size = array.size.toLong().toVariableLengthBytes()
        val content = array.flatMap { it.toVariableLengthBytes().toList() }.toByteArray()
        assertContentEquals(size + content + byteArrayOf(0), schema.serialize(array))
    }

    @Test
    fun `string map is encoded using size + contents + 0 ending`() {
        val schema = Schema.stringMap(Schema.long())
        val value = mapOf("a" to 1L, "b" to 2L)
        val size = value.size.toLong().toVariableLengthBytes()
        val bytes = value.flatMap { (k, v) -> (k.toEncodedUtf8Bytes() + v.toVariableLengthBytes()).toList() }
            .toByteArray()
        assertContentEquals(size + bytes + byteArrayOf(0), schema.serialize(value))
    }

    private fun Long.toVariableLengthBytes(): ByteArray =
        ByteArrayOutputStream().use { out ->
            EncoderFactory.get().directBinaryEncoder(out, null).also { it.writeLong(this) }
            out.flush()
            out.toByteArray()
        }

    private fun String.toEncodedUtf8Bytes(): ByteArray =
        toByteArray(Charsets.UTF_8).let { bytes ->
            bytes.size.toLong().toVariableLengthBytes() + bytes
        }
}

sealed interface UnionSimple {
    data class First(val data: Long) : UnionSimple
    data class Second(val data: String) : UnionSimple
}

fun Schema.Companion.first(): Schema<UnionSimple.First> =
    record(
        field(long(), "a") { data },
        UnionSimple::First
    )

fun Schema.Companion.second(): Schema<UnionSimple.Second> =
    record(
        field(string(), "b") { data },
        UnionSimple::Second
    )

fun Schema.Companion.unionSimple(): Schema<UnionSimple> =
    union(
        case(first()),
        case(second())
    )

fun Schema.Companion.unionFlipped(): Schema<UnionSimple> =
    union(
        case(second()),
        case(first())
    )
