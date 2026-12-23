# Avro

`toAvroSchema()` renders a `Schema` as an Avro schema. There are two encodings:

| Encoding | Use it for | Write | Read |
|----------|------------|-------|------|
| Plain Avro binary | HTTP bodies (`http-avro` uses it) | `BinarySerialization.serialize(value)` | `BinaryDeserialization.deserialize(bytes)` |
| Confluent's Schema Registry format | Kafka messages | `RegistryMessage.serializeMessage(schemaId, value)` | `RegistryMessage.deserializeMessage(message) { id -> writerSchema }` |

A registry message is a zero byte, the 4-byte schema id, then the plain bytes. Pass the id your registry gave the schema, and look up the schema for the id when you read. A top-level byte array follows the id with no length, as Confluent writes it.

A null registry message is a Kafka delete, and reads as null for every schema.
