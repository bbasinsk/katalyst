package io.github.bbasinsk.schema.avro

import io.github.bbasinsk.schema.Schema
import org.apache.avro.generic.GenericData
import org.apache.avro.generic.GenericDatumWriter
import org.apache.avro.io.EncoderFactory
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/** Plain Avro binary: the value alone, with nothing that names its schema. HTTP bodies use it as is; Kafka messages wrap it in a [RegistryMessage]. */
object BinarySerialization {
    private val encoderFactory: EncoderFactory = EncoderFactory.get()

    fun <A> Schema<A>.serialize(value: A): ByteArray =
        ByteArrayOutputStream().also { out ->
            val encoder = encoderFactory.binaryEncoder(out, null)
            GenericDatumWriter<Any?>(toAvroSchema()).write(encode(value), encoder)
            encoder.flush()
        }.toByteArray()

    // Output is GenericData.Record, GenericData.Array, GenericData.EnumSymbol, Map, ByteBuffer, primitive (String, Int, etc), or null
    @Suppress("UNCHECKED_CAST") // Due to type erasure
    private fun <A> Schema<A>.encode(value: A): Any? =
        when (this) {
            is Schema.Empty -> null
            // Unreachable via serialize(): toAvroSchema() throws first. Kept for exhaustive `when`.
            is Schema.Dynamic -> error("Schema.Dynamic is not supported in Avro")
            is Schema.Bytes -> ByteBuffer.wrap(value as ByteArray)
            is Schema.Primitive -> when (this) {
                is Schema.Primitive.Boolean -> value
                is Schema.Primitive.Double -> value
                is Schema.Primitive.Enumeration<*> -> GenericData.EnumSymbol(toAvroSchema(), value.toString())
                is Schema.Primitive.Float -> value
                is Schema.Primitive.Int -> value
                is Schema.Primitive.Long -> value
                is Schema.Primitive.String -> value
            }

            is Schema.Lazy -> this.schema().encode(value)
            is Schema.Metadata -> this.schema.encode(value)
            is Schema.OrElse<A, *> -> this.preferred.encode(value)
            is Schema.Optional<*> -> if (value == null) null else (schema as Schema<Any>).encode(value)
            is Schema.Default -> schema.encode(value)
            is Schema.Transform<A, *> -> (schema as Schema<Any?>).encode(encode(value))
            is Schema.Union -> unsafeCases.firstNotNullOf { case ->
                case.deconstruct(value)?.let { value ->
                    (case.schema as Schema<Any?>).encode(value)
                }
            }

            is Schema.Record -> {
                GenericData.Record(toAvroSchema()).also { data ->
                    unsafeFields.forEach { field ->
                        val fieldValue = field.extract(value)
                        data.put(field.name, (field.schema as Schema<Any?>).encode(fieldValue))
                    }
                }
            }

            is Schema.Collection<*> ->
                GenericData.Array(toAvroSchema(), (value as List<Any?>).map { (itemSchema as Schema<Any?>).encode(it) })

            is Schema.StringMap<*> -> (value as Map<String, Any?>)
                .mapValues { (_, value) -> (valueSchema as Schema<Any?>).encode(value) }
        }

}
