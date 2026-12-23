# Avro

`toAvroSchema()` renders a `Schema` as an Avro schema. There are two encodings:

- **Plain Avro binary**, for HTTP bodies. `http-avro` uses it.
- **Confluent's Schema Registry format**, for Kafka messages.

```kotlin
import io.github.bbasinsk.schema.avro.BinaryDeserialization.deserialize
import io.github.bbasinsk.schema.avro.BinarySerialization.serialize
import io.github.bbasinsk.schema.avro.RegistryMessage.deserializeMessage
import io.github.bbasinsk.schema.avro.RegistryMessage.serializeMessage

val bytes = personSchema.serialize(person)
val decoded = personSchema.deserialize(bytes)

val message = personSchema.serializeMessage(schemaId, person)
val received = personSchema.deserializeMessage(message) { id -> registeredSchema(id) }
```

A registry message is a zero byte, the 4-byte schema id, then the plain bytes. Pass the id your registry gave the schema, and look up the schema for the id when you read. A top-level byte array follows the id with no length, as Confluent writes it.

A null registry message is a Kafka delete, and reads as null for every schema.
