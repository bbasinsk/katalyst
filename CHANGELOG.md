# Changelog

## [0.12.1](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.12.0...katalyst-v0.12.1) (2026-12-29)


### Bug Fixes

* **http:** load docs page libraries at fixed versions ([#171](https://github.com/bbasinsk/katalyst/issues/171)) ([d755d9a](https://github.com/bbasinsk/katalyst/commit/d755d9a89e8da5d7e38c5fca9bf7a49c1435ee44))

## [0.12.0](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.11.0...katalyst-v0.12.0) (2026-12-23)


### ⚠ BREAKING CHANGES

* **http:** `avro/binary` HTTP bodies no longer start with a zero byte and a schema ID, so both sides must upgrade together. A null optional value is one zero byte instead of an empty body, and bytes left over after the value make a body invalid. In schema-avro, `serialize(schemaId, value)` is now `serializeMessage`, `deserialize(payload) { id -> schema }` is now `deserializeMessage`, and `deserializeIgnoringSchemaId` and `ByteAllocation` are removed.
* **http:** `BodySchema.avro` and `ContentType.Avro` moved to the `io.github.bbasinsk:http-avro` module. Add it and import `io.github.bbasinsk.http.avro.avro`. If you call `schema-avro` directly, add that dependency too. Avro responses now have the declared content type `avro/binary` instead of `application/octet-stream`. The client now encodes Avro bodies itself, so pass it the typed value, not encoded bytes.

### Features

* **http:** make Avro opt-in and stop shipping example-only libraries ([#166](https://github.com/bbasinsk/katalyst/issues/166)) ([9344985](https://github.com/bbasinsk/katalyst/commit/93449855b3ef54e9953267916061287e4db4a315))
* **http:** send HTTP Avro bodies as plain Avro ([#168](https://github.com/bbasinsk/katalyst/issues/168)) ([0119ff5](https://github.com/bbasinsk/katalyst/commit/0119ff5c1bdd4ac1b41d7c86e7a03c9d485cfddd))


### Bug Fixes

* **validation:** decode long lists in linear time ([#169](https://github.com/bbasinsk/katalyst/issues/169)) ([b525f12](https://github.com/bbasinsk/katalyst/commit/b525f12586091b5640eaf1c47a4f9ec929f68dbc))

## [0.11.0](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.10.0...katalyst-v0.11.0) (2026-12-20)


### ⚠ BREAKING CHANGES

* **http:** HttpResult.NetworkError(cause) is now HttpResult.Unexpected(failure: CallFailure).

### Features

* **http:** tell a dropped connection from a server error, and record abandoned uploads as 499 ([#164](https://github.com/bbasinsk/katalyst/issues/164)) ([ca63007](https://github.com/bbasinsk/katalyst/commit/ca63007286a6de35bf05225868f2503ca7827b9f))

## [0.10.0](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.9.0...katalyst-v0.10.0) (2026-12-10)


### ⚠ BREAKING CHANGES

* **http:** a token check that throws to reject a token now produces 500. Return null instead.
* **http:** AuthResult has a new Challenge case. An exhaustive `when` over AuthResult must handle it.
* **schema:** refuse a record constructor's require or check failure as invalid input ([#159](https://github.com/bbasinsk/katalyst/issues/159))
* Katalyst no longer publishes iosX64 artifacts. Build for iosSimulatorArm64 on Apple silicon instead.

### Bug Fixes

* **http:** answer 500 when a token check throws, not a credential failure ([#163](https://github.com/bbasinsk/katalyst/issues/163)) ([cd9fdce](https://github.com/bbasinsk/katalyst/commit/cd9fdce983f395f9f0d97ba230e6bc375984928a))
* **http:** let required auth answer 401 with a WWW-Authenticate challenge ([#161](https://github.com/bbasinsk/katalyst/issues/161)) ([fdcbff3](https://github.com/bbasinsk/katalyst/commit/fdcbff34d6704d04761055ea148435094d895126))
* **schema:** refuse a record constructor's require or check failure as invalid input ([#159](https://github.com/bbasinsk/katalyst/issues/159)) ([fc3559e](https://github.com/bbasinsk/katalyst/commit/fc3559ed2657a712dd0de5966f1692a2069f0953))


### Build System

* publish fewer files to Maven Central ([#156](https://github.com/bbasinsk/katalyst/issues/156)) ([6318349](https://github.com/bbasinsk/katalyst/commit/63183497c41f7d0c392cf56c2c130edfd0d8f7ec))

## [0.9.0](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.8.1...katalyst-v0.9.0) (2026-12-05)


### ⚠ BREAKING CHANGES

* **schema:** Schema.default moved from a member to an extension in io.github.bbasinsk.schema. Files outside that package must import io.github.bbasinsk.schema.default, and callers must recompile. Generic callers of Schema<T>.default(t) need T : Any.
* **http:** the Response.success, Response.error and Response.streaming* companion factories are removed. In a handler, call success(...), error(...) or streaming*(...) without the Response prefix. HttpEndpoint.handle now has a ResponseScope<Error, Output> receiver; run a handler with HttpEndpoint.respond(request).
* published libraries and the OpenAPI Gradle plugin now target Java 21. Consumers need JDK 21 or later, including the Gradle daemon that loads the plugin.

### Features

* **http:** type handler responses to the endpoint ([#150](https://github.com/bbasinsk/katalyst/issues/150)) ([54cbb7c](https://github.com/bbasinsk/katalyst/commit/54cbb7c549140960a2f072b3ba40614841f371be))
* **schema:** allow one .optional() or .default() per schema ([#153](https://github.com/bbasinsk/katalyst/issues/153)) ([9809207](https://github.com/bbasinsk/katalyst/commit/9809207fdf29d4604496551af440dbb45f3c0ba4))


### Bug Fixes

* **http:** keep error(value) unambiguous when the endpoint error type is Any? ([#151](https://github.com/bbasinsk/katalyst/issues/151)) ([a503745](https://github.com/bbasinsk/katalyst/commit/a5037457ed4a6974ec9747826cebd3cac555a939))
* **openapi:** mark union schemas as type object ([#152](https://github.com/bbasinsk/katalyst/issues/152)) ([4474964](https://github.com/bbasinsk/katalyst/commit/4474964241c20f5b55808aed32e773ffbd2a0e78))
* **schema:** state .default() values in OpenAPI and Avro ([#154](https://github.com/bbasinsk/katalyst/issues/154)) ([8161006](https://github.com/bbasinsk/katalyst/commit/8161006da4686e6db84d1094945d7b5c559c60a6))
* **schema:** state optional and default fields correctly in OpenAPI and Avro ([#142](https://github.com/bbasinsk/katalyst/issues/142)) ([9ae5ae5](https://github.com/bbasinsk/katalyst/commit/9ae5ae58ffc9f2eb88bf9dcc3d63752c82a32375))


### Build System

* compile with JDK 21 and keep Java 17 bytecode ([#148](https://github.com/bbasinsk/katalyst/issues/148)) ([827d733](https://github.com/bbasinsk/katalyst/commit/827d733ed22e20fa5da9c401e2c502ade4153863))

## [0.8.1](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.8.0...katalyst-v0.8.1) (2026-12-01)


### Bug Fixes

* **schema:** keep a record field patch that is left out or null ([#146](https://github.com/bbasinsk/katalyst/issues/146)) ([3715afa](https://github.com/bbasinsk/katalyst/commit/3715afabc4f74c2b6e1b1c35e04ef6fa9206b638))

## [0.8.0](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.7.3...katalyst-v0.8.0) (2026-11-15)


### ⚠ BREAKING CHANGES

* **openapi:** OpenAPI outputFile must stay inside layout.buildDirectory. Copy generated output in an explicit update task to maintain a committed spec.

### Bug Fixes

* **openapi:** keep generated specs inside the build directory ([#144](https://github.com/bbasinsk/katalyst/issues/144)) ([c09cbfd](https://github.com/bbasinsk/katalyst/commit/c09cbfd18f12c31d7df04cd585b443a1ac4b73c8))

## [0.7.3](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.7.2...katalyst-v0.7.3) (2026-10-05)


### Bug Fixes

* **schema:** add omitDefaults to JsonEncodingConfig to skip default fields ([#138](https://github.com/bbasinsk/katalyst/issues/138)) ([3226e25](https://github.com/bbasinsk/katalyst/commit/3226e25d780a729fc3c3dea3c1b22ee7627eb544))

## [0.7.2](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.7.1...katalyst-v0.7.2) (2026-10-04)


### Bug Fixes

* **schema:** add omitDefaults to toJsonSchema to leave fields optional ([#136](https://github.com/bbasinsk/katalyst/issues/136)) ([14e47a7](https://github.com/bbasinsk/katalyst/commit/14e47a7762f0d3a8941ffe308bc473fca232e505))

## [0.7.1](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.7.0...katalyst-v0.7.1) (2026-10-02)


### Bug Fixes

* **schema:** let nullable enumerations validate null ([#134](https://github.com/bbasinsk/katalyst/issues/134)) ([8ed1401](https://github.com/bbasinsk/katalyst/commit/8ed140149352c95d038c98fbfe6b8afbe192e17c))

## [0.7.0](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.6.3...katalyst-v0.7.0) (2026-10-02)


### Features

* **schema:** derive patches from schemas with keyed list upserts ([#132](https://github.com/bbasinsk/katalyst/issues/132)) ([92de376](https://github.com/bbasinsk/katalyst/commit/92de3768be4449a95c9e25d7a85a2b48fd7c1061))

## [0.6.3](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.6.2...katalyst-v0.6.3) (2026-09-21)


### Bug Fixes

* **ci:** skip obsolete Android SDK tools package ([#130](https://github.com/bbasinsk/katalyst/issues/130)) ([dd281c8](https://github.com/bbasinsk/katalyst/commit/dd281c865a5892165e1d133242f931792391c3c7))

## [0.6.2](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.6.1...katalyst-v0.6.2) (2026-09-21)


### Bug Fixes

* **openapi:** reuse shared union case schemas ([#128](https://github.com/bbasinsk/katalyst/issues/128)) ([b78da72](https://github.com/bbasinsk/katalyst/commit/b78da721401d3b03bcaff59e9ba9318b0b632124))

## [0.6.1](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.6.0...katalyst-v0.6.1) (2026-09-14)


### Bug Fixes

* **schema:** wrap annotated JSON Schema references ([#125](https://github.com/bbasinsk/katalyst/issues/125)) ([10a3a06](https://github.com/bbasinsk/katalyst/commit/10a3a068e30da5072ca22768c2a6483ee247e9af))

## [0.6.0](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.5.3...katalyst-v0.6.0) (2026-09-14)


### ⚠ BREAKING CHANGES

* **http:** ParamsSchema.parse returns Validation<ParamError, A>, and parseCatching is removed. ParamSchema.parse requires a source and returns Validation. Parsing consumes schema path positions even on failure.

### Features

* **http:** accumulate parameter validation errors ([#123](https://github.com/bbasinsk/katalyst/issues/123)) ([5b745eb](https://github.com/bbasinsk/katalyst/commit/5b745ebdd087fa587a3a668573a0898c21683694))
* **schema:** support JSON Schema format metadata ([#122](https://github.com/bbasinsk/katalyst/issues/122)) ([32c8ad3](https://github.com/bbasinsk/katalyst/commit/32c8ad3988cfbff8ddece86571e96b4d636d656b))

## [0.5.3](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.5.2...katalyst-v0.5.3) (2026-09-01)


### Bug Fixes

* **openapi:** load scanned classes with runtime dependencies ([#120](https://github.com/bbasinsk/katalyst/issues/120)) ([f7dfe0c](https://github.com/bbasinsk/katalyst/commit/f7dfe0c8289ee9599563f99ec9c97581da6883b6))

## [0.5.2](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.5.1...katalyst-v0.5.2) (2026-08-19)


### Bug Fixes

* **build:** publish KLIBs with Kotlin 2.2 ([#118](https://github.com/bbasinsk/katalyst/issues/118)) ([304b35e](https://github.com/bbasinsk/katalyst/commit/304b35ef6240413d83498c4066414c463b6a59d9))

## [0.5.1](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.5.0...katalyst-v0.5.1) (2026-08-04)


### Bug Fixes

* **http:** handle invalid request parameters ([#116](https://github.com/bbasinsk/katalyst/issues/116)) ([2776c1e](https://github.com/bbasinsk/katalyst/commit/2776c1ef3914fea7467b6aa1e61b00f5d24922de))

## [0.5.0](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.4.10...katalyst-v0.5.0) (2026-07-30)


### ⚠ BREAKING CHANGES

* **schema:** literal-preserving JsonValue numbers ([#114](https://github.com/bbasinsk/katalyst/issues/114))

### Features

* **schema:** literal-preserving JsonValue numbers ([#114](https://github.com/bbasinsk/katalyst/issues/114)) ([8540452](https://github.com/bbasinsk/katalyst/commit/8540452b08c7a9f1d5b0ac5529c59aca98cc54f5))

## [0.4.10](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.4.9...katalyst-v0.4.10) (2026-04-29)


### Bug Fixes

* **schema:** add Record0 for empty records and union empty cases ([#110](https://github.com/bbasinsk/katalyst/issues/110)) ([091134f](https://github.com/bbasinsk/katalyst/commit/091134fa982ccedbe3e22c6fe75306df23bdf883))

## [0.4.9](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.4.8...katalyst-v0.4.9) (2026-04-21)


### Bug Fixes

* **client:** typed stream outcome via HttpResult&lt;E, Flow&lt;SSEEvent&lt;O&gt;&gt;&gt; ([#108](https://github.com/bbasinsk/katalyst/issues/108)) ([2b9c2dc](https://github.com/bbasinsk/katalyst/commit/2b9c2dc6024983e5ef767ad5c2813ff4e5a2f32f))

## [0.4.8](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.4.7...katalyst-v0.4.8) (2026-04-13)


### Bug Fixes

* move auto-rendering of openapi out of http handler ([#106](https://github.com/bbasinsk/katalyst/issues/106)) ([4869d67](https://github.com/bbasinsk/katalyst/commit/4869d67aad0b3918dac56c99a758432066fc479d))

## [0.4.7](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.4.6...katalyst-v0.4.7) (2026-04-07)


### Bug Fixes

* only scan user and project-dependency classes for endpoint groups ([5f541b5](https://github.com/bbasinsk/katalyst/commit/5f541b542f0fb164c7396eb7d2cd4246ad572a6c)), closes [#102](https://github.com/bbasinsk/katalyst/issues/102)

## [0.4.6](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.4.5...katalyst-v0.4.6) (2026-04-07)


### Bug Fixes

* catch Throwable instead of Exception in KatalystClient.call() ([5092e13](https://github.com/bbasinsk/katalyst/commit/5092e13f44f89a747fc9a49cba53f3e377917e48))
* skip setting request body for empty body schemas in KatalystClient ([e3f2cfc](https://github.com/bbasinsk/katalyst/commit/e3f2cfc562de351f8ab1ac64178e07d6121c26c7))

## [0.4.5](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.4.4...katalyst-v0.4.5) (2026-04-07)


### Bug Fixes

* log classloading errors during OpenAPI endpoint discovery ([70be11d](https://github.com/bbasinsk/katalyst/commit/70be11d8197d6915c9fa01852fab615dcca08ad8)), closes [#102](https://github.com/bbasinsk/katalyst/issues/102)

## [0.4.4](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.4.3...katalyst-v0.4.4) (2026-04-07)


### Bug Fixes

* only scan user classes for endpoint groups in OpenAPI generator ([b3708f7](https://github.com/bbasinsk/katalyst/commit/b3708f7e6ca0f1ac3e2b6f070bdccbedd1583764))

## [0.4.3](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.4.2...katalyst-v0.4.3) (2026-04-07)


### Bug Fixes

* ensure deterministic key ordering in generated OpenAPI spec ([4c1d2f3](https://github.com/bbasinsk/katalyst/commit/4c1d2f321fa456dc515b9e132d18929bae281a54))
* only scan user classes for endpoint groups in OpenAPI generator ([5d39531](https://github.com/bbasinsk/katalyst/commit/5d39531de8706be0dae5fc6a8cdf5d88164984eb))

## [0.4.2](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.4.1...katalyst-v0.4.2) (2026-04-06)


### Bug Fixes

* add input parameter to client stream() for POST body support ([4925ee5](https://github.com/bbasinsk/katalyst/commit/4925ee5aa946cbc92ea5fd2eb27dc33cb080bcd1))

## [0.4.1](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.4.0...katalyst-v0.4.1) (2026-04-06)


### Bug Fixes

* handle null KType.classifier on Kotlin/JS in qualifiedTypeName ([d595d82](https://github.com/bbasinsk/katalyst/commit/d595d823ef71f8beb4b31da6b60d88af618698f1))

## [0.4.0](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.3.7...katalyst-v0.4.0) (2026-04-06)


### Features

* add Kotlin/JS browser and Node.js targets ([#97](https://github.com/bbasinsk/katalyst/issues/97)) ([c9c2c7f](https://github.com/bbasinsk/katalyst/commit/c9c2c7fa62c681031e73e65f5ebc92c26174273a))


### Bug Fixes

* add Cache-Control no-store header to SSE stream requests ([c787183](https://github.com/bbasinsk/katalyst/commit/c7871833742012a512644c965acf8be5d8b2ca2a))
* support composite auth schemas with or combinator ([#96](https://github.com/bbasinsk/katalyst/issues/96)) ([1e6938c](https://github.com/bbasinsk/katalyst/commit/1e6938c2dff580f46f373c4dd9dc4ed2c6489fd7))

## [0.3.7](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.3.6...katalyst-v0.3.7) (2026-03-18)


### Bug Fixes

* omit null optional query params and headers instead of rendering as 'null' ([82291dd](https://github.com/bbasinsk/katalyst/commit/82291dd6f5301da50e3390466392562916de159f))

## [0.3.6](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.3.5...katalyst-v0.3.6) (2026-03-18)


### Bug Fixes

* add instant() schema ([a1c2b37](https://github.com/bbasinsk/katalyst/commit/a1c2b37f9523005499bd079aebe709edd1b7a73e))
* tupleOf constructors taking list of args to tuples ([1496986](https://github.com/bbasinsk/katalyst/commit/149698648926969ef5b257f26659ea5b8051344e))

## [0.3.5](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.3.4...katalyst-v0.3.5) (2026-03-04)


### Bug Fixes

* handle client cancellation ([e7023e3](https://github.com/bbasinsk/katalyst/commit/e7023e3fb576a4c56d93fc6f92a599989e646a66))

## [0.3.4](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.3.3...katalyst-v0.3.4) (2026-03-04)


### Bug Fixes

* add maxRecursionDepth to toSchemaObject for recursive unions ([#90](https://github.com/bbasinsk/katalyst/issues/90)) ([e8518d1](https://github.com/bbasinsk/katalyst/commit/e8518d1d6ab4dfbe76d8e65f533490b1aed379a0))
* replace respondTextWriter with WriteChannelContent for SSE ([bc03ea9](https://github.com/bbasinsk/katalyst/commit/bc03ea9f0a92eea3e9dc595a52937edab802c959))
* use kotlinx-free serde for ktor 3 usage ([#88](https://github.com/bbasinsk/katalyst/issues/88)) ([4924165](https://github.com/bbasinsk/katalyst/commit/492416536b4a505bed29624b4d1884294b50bf63))
* use performant byte decoding ([f8444f6](https://github.com/bbasinsk/katalyst/commit/f8444f6843141cb962816557a4969ccc42c70710))

## [0.3.3](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.3.2...katalyst-v0.3.3) (2026-03-04)


### Bug Fixes

* json decoder ([#85](https://github.com/bbasinsk/katalyst/issues/85)) ([c0e3aab](https://github.com/bbasinsk/katalyst/commit/c0e3aaba1d5f65a3cdc80bb53cd6b158809b1d67))
* skip body read for empty schema to unblock h2c ([8ba6448](https://github.com/bbasinsk/katalyst/commit/8ba6448913d83fe28ba74549806ca728d1a06579))

## [0.3.2](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.3.1...katalyst-v0.3.2) (2026-03-04)


### Bug Fixes

* recursive union unrolling for JSON Schema ([#84](https://github.com/bbasinsk/katalyst/issues/84)) ([ba42c30](https://github.com/bbasinsk/katalyst/commit/ba42c30af106e2cf44ebf7d434a100b763bec1b2))

## [0.3.1](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.3.0...katalyst-v0.3.1) (2026-02-19)


### Bug Fixes

* schema value encodings ([#82](https://github.com/bbasinsk/katalyst/issues/82)) ([613a164](https://github.com/bbasinsk/katalyst/commit/613a1648653258988b71454676dae0b819053bcc))

## [0.3.0](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.2.9...katalyst-v0.3.0) (2026-02-18)


### Features

* support dynamic schema values ([#80](https://github.com/bbasinsk/katalyst/issues/80)) ([553f2f1](https://github.com/bbasinsk/katalyst/commit/553f2f19b1dbf093c806be2ba1f7b39b37dc3968))

## [0.2.9](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.2.8...katalyst-v0.2.9) (2026-02-18)


### Bug Fixes

* implement json pretty print ([679d045](https://github.com/bbasinsk/katalyst/commit/679d045458407f85bf58b1ba47e718818845fdf3))
* use non kotlin.serialization config for encoding ([3158742](https://github.com/bbasinsk/katalyst/commit/3158742c669c806374330c165ec2c69810025755))

## [0.2.8](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.2.7...katalyst-v0.2.8) (2026-02-18)


### Bug Fixes

* handle heartbeat deserialization in SSE apis ([bc817e3](https://github.com/bbasinsk/katalyst/commit/bc817e3fcc40de149ac2fce1139eee97dfa7d71a))

## [0.2.7](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.2.6...katalyst-v0.2.7) (2026-02-17)


### Bug Fixes

* **http-client-ktor-3:** client multipart, image, avro request support ([#76](https://github.com/bbasinsk/katalyst/issues/76)) ([14e23b5](https://github.com/bbasinsk/katalyst/commit/14e23b54b11dfed9adf57f3ee1220a2f0afe133f))

## [0.2.6](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.2.5...katalyst-v0.2.6) (2026-02-17)


### Bug Fixes

* **json-schema:** simplify type json-schema descriptions ([185e28f](https://github.com/bbasinsk/katalyst/commit/185e28f30fb3e51a9b136eb850ce953bb107acac))

## [0.2.5](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.2.4...katalyst-v0.2.5) (2026-02-13)


### Bug Fixes

* implement http definition to use client methods ([#71](https://github.com/bbasinsk/katalyst/issues/71)) ([f732325](https://github.com/bbasinsk/katalyst/commit/f73232516facf8efd9ff6aa284bf56fa38fa7cb0))
* publish multiplatform client ([811d3cf](https://github.com/bbasinsk/katalyst/commit/811d3cffa338ae1f88d1dba95862a4108ce47d05))
* set up android build w/ gradle 9 ([#73](https://github.com/bbasinsk/katalyst/issues/73)) ([b9dc7be](https://github.com/bbasinsk/katalyst/commit/b9dc7be57f9f9ed4ad429128e4b3c4bf282af997))

## [0.2.4](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.2.3...katalyst-v0.2.4) (2026-02-13)


### Bug Fixes

* add ios multiplatform support ([3c4371f](https://github.com/bbasinsk/katalyst/commit/3c4371f9cb7306103e9ab4d2fcf95abb217d2ec1))

## [0.2.3](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.2.2...katalyst-v0.2.3) (2026-02-07)


### Bug Fixes

* handle nested unions and special floating point ([#69](https://github.com/bbasinsk/katalyst/issues/69)) ([3769802](https://github.com/bbasinsk/katalyst/commit/37698021f5c8652d634f6e97ec5d2cba6f4d792c))

## [0.2.2](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.2.1...katalyst-v0.2.2) (2026-02-07)


### Bug Fixes

* **ktor3:** fix stack overflow in receiveJson for Schema.Transform ([97d0944](https://github.com/bbasinsk/katalyst/commit/97d094441dc64cb2cefe821269597cbd5b052ca8))
* **performance:** encode json directly into bytes ([#68](https://github.com/bbasinsk/katalyst/issues/68)) ([487c6c5](https://github.com/bbasinsk/katalyst/commit/487c6c5b286e15a97f06306d2c23600e847b6f40))

## [0.2.1](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.2.0...katalyst-v0.2.1) (2026-02-04)


### Bug Fixes

* allow for static auth handler for dev override ([#64](https://github.com/bbasinsk/katalyst/issues/64)) ([5f5b963](https://github.com/bbasinsk/katalyst/commit/5f5b9636c508b7b05cc8422f072485c67ca52897))

## [0.2.0](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.32...katalyst-v0.2.0) (2026-02-02)


### Features

* **http:** add configurable auth failure behavior ([#62](https://github.com/bbasinsk/katalyst/issues/62)) ([92ff7e9](https://github.com/bbasinsk/katalyst/commit/92ff7e98f164cce37065bf74cf3b6ff9e1d9c309))

## [0.1.32](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.31...katalyst-v0.1.32) (2026-01-30)


### Bug Fixes

* don't log cancellation exception ([b7a4923](https://github.com/bbasinsk/katalyst/commit/b7a492379f35317b85973a11881f93a5b15ef9f8))
* remove exception from log ([36a0095](https://github.com/bbasinsk/katalyst/commit/36a0095adedf3d56a1673bf0f7d52ca16be5134f))

## [0.1.31](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.30...katalyst-v0.1.31) (2026-01-29)


### Bug Fixes

* handle CancellationException ([cef906e](https://github.com/bbasinsk/katalyst/commit/cef906ef163ad668b5595f52b6dfa9c7e6ea728b))

## [0.1.30](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.29...katalyst-v0.1.30) (2026-01-29)


### Bug Fixes

* Update Kotlin/Ktor versions and document JDK 17 baseline ([#58](https://github.com/bbasinsk/katalyst/issues/58)) ([6d062e0](https://github.com/bbasinsk/katalyst/commit/6d062e0bc7ae5203609f45542a852db5faaaa4a1))

## [0.1.29](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.28...katalyst-v0.1.29) (2026-01-22)


### Bug Fixes

* short circuit on channel exception ([ef504b6](https://github.com/bbasinsk/katalyst/commit/ef504b68ace6617091f905464e82e7f56e9c25cd))

## [0.1.28](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.27...katalyst-v0.1.28) (2026-01-21)


### Bug Fixes

* cleanup duplicate code ([1cecb4b](https://github.com/bbasinsk/katalyst/commit/1cecb4b521a02cc87f8cdc9dc721e81857cc275c))

## [0.1.27](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.26...katalyst-v0.1.27) (2026-01-21)


### Bug Fixes

* catch write closed on cleanup ([8f29d1c](https://github.com/bbasinsk/katalyst/commit/8f29d1c8fcab05433604b14b7ed5210f34b16daf))

## [0.1.26](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.25...katalyst-v0.1.26) (2026-01-21)


### Bug Fixes

* handle ClosedByteChannelException ([#53](https://github.com/bbasinsk/katalyst/issues/53)) ([a0fdc61](https://github.com/bbasinsk/katalyst/commit/a0fdc61d25f3c9a80d3ac9486427308d55eef0fb))

## [0.1.25](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.24...katalyst-v0.1.25) (2026-01-20)


### Bug Fixes

* handle SSE channel close gracefully when client disconnects ([#51](https://github.com/bbasinsk/katalyst/issues/51)) ([974ad7e](https://github.com/bbasinsk/katalyst/commit/974ad7e5961c92737306f47591508ec5b4f73c54))

## [0.1.24](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.23...katalyst-v0.1.24) (2026-01-05)


### Bug Fixes

* add cookie auth support ([#49](https://github.com/bbasinsk/katalyst/issues/49)) ([328abc0](https://github.com/bbasinsk/katalyst/commit/328abc06f25fe8f33aa2589941fbc2336c6e71c3))

## [0.1.23](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.22...katalyst-v0.1.23) (2025-12-30)


### Bug Fixes

* add patch http method ([056283d](https://github.com/bbasinsk/katalyst/commit/056283df2a51d5852708968e106ffbb9fcfe99dd))
* cleaner optional validation ([9ea4e2c](https://github.com/bbasinsk/katalyst/commit/9ea4e2cf7dc328653f5176ea4ea1ea57a350b2eb))

## [0.1.22](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.21...katalyst-v0.1.22) (2025-12-29)


### Bug Fixes

* http error handling ([#46](https://github.com/bbasinsk/katalyst/issues/46)) ([5cd8cf6](https://github.com/bbasinsk/katalyst/commit/5cd8cf6d9efde97e99ff3bdcac5b306a83740c16))

## [0.1.21](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.20...katalyst-v0.1.21) (2025-12-28)


### Bug Fixes

* add auth support ([#45](https://github.com/bbasinsk/katalyst/issues/45)) ([6b473af](https://github.com/bbasinsk/katalyst/commit/6b473af8ad0335fa33942d788e95ec9e56224c6b))
* simplify record fns ([#43](https://github.com/bbasinsk/katalyst/issues/43)) ([ca22c5d](https://github.com/bbasinsk/katalyst/commit/ca22c5dac11832b1a272736de29dd11303a7ca2d))

## [0.1.20](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.19...katalyst-v0.1.20) (2025-12-13)


### Bug Fixes

* SSE streaming support ([dde192b](https://github.com/bbasinsk/katalyst/commit/dde192baa8996eb917e5f0d3af9b7317a390ae70))

## [0.1.19](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.18...katalyst-v0.1.19) (2025-12-05)


### Bug Fixes

* 22 arity ([6526f98](https://github.com/bbasinsk/katalyst/commit/6526f98528e46a3c75f2be523b61cc0afc8ff868))

## [0.1.18](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.17...katalyst-v0.1.18) (2025-12-05)


### Bug Fixes

* clean up path-param tuple arity ([#32](https://github.com/bbasinsk/katalyst/issues/32)) ([4f384ff](https://github.com/bbasinsk/katalyst/commit/4f384ff88f5d14c30b4bc754cd0a6c12533ef564))

## [0.1.17](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.16...katalyst-v0.1.17) (2025-12-03)


### Bug Fixes

* implement form-url encoded support ([#36](https://github.com/bbasinsk/katalyst/issues/36)) ([d317c08](https://github.com/bbasinsk/katalyst/commit/d317c08cfbf31b1ffed1c8be85b3ebe3d1c2a739))

## [0.1.16](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.15...katalyst-v0.1.16) (2025-12-03)


### Bug Fixes

* handle empty string params ([#34](https://github.com/bbasinsk/katalyst/issues/34)) ([8a6824a](https://github.com/bbasinsk/katalyst/commit/8a6824a9ffea3e4eecf9f30cc3ba227b5630302e))

## [0.1.15](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.14...katalyst-v0.1.15) (2025-12-03)


### Bug Fixes

* handle nullable query params ([acdebbc](https://github.com/bbasinsk/katalyst/commit/acdebbc0e45ceb5b34e39ffcaa6f2c64b4064515))

## [0.1.14](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.13...katalyst-v0.1.14) (2025-12-02)


### Bug Fixes

* properly parse complicated collection values from query params ([4d142f9](https://github.com/bbasinsk/katalyst/commit/4d142f9448a9e0185b5d96572f6a1c72086378bb))

## [0.1.13](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.12...katalyst-v0.1.13) (2025-12-01)


### Bug Fixes

* try upping tupleValues arity to 12 ([3b61f3b](https://github.com/bbasinsk/katalyst/commit/3b61f3bea2138731c80fb1d127f23d946a4b4bd9))

## [0.1.12](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.11...katalyst-v0.1.12) (2025-12-01)


### Bug Fixes

* handle varying content types, handle json string response ([f2bebe1](https://github.com/bbasinsk/katalyst/commit/f2bebe14d008d4a3b604fc46c37da25377f1f120))
* support html response ([e8261f5](https://github.com/bbasinsk/katalyst/commit/e8261f531e1297cb845b1cc491f17bb0253d89c5))

## [0.1.11](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.10...katalyst-v0.1.11) (2025-10-16)


### Bug Fixes

* handle recursive `lazy` definitions ([#25](https://github.com/bbasinsk/katalyst/issues/25)) ([0d4085a](https://github.com/bbasinsk/katalyst/commit/0d4085a9beb890715c1e06ec4bd353502f80160a))

## [0.1.10](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.9...katalyst-v0.1.10) (2025-10-16)


### Bug Fixes

* use reified type info for generic dtos ([#22](https://github.com/bbasinsk/katalyst/issues/22)) ([f0fe997](https://github.com/bbasinsk/katalyst/commit/f0fe997b629b12059813c184f7bc3bcf5b60085d))

## [0.1.9](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.8...katalyst-v0.1.9) (2025-10-06)


### Bug Fixes

* plugin metadata and configuration ([#20](https://github.com/bbasinsk/katalyst/issues/20)) ([02312c8](https://github.com/bbasinsk/katalyst/commit/02312c8681dca5c1cc7a411b88bbceb666932fe4))

## [0.1.8](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.7...katalyst-v0.1.8) (2025-10-06)


### Bug Fixes

* specify jvm variants to avoid multi-platform resolution issue ([979e1a7](https://github.com/bbasinsk/katalyst/commit/979e1a7405d061d9b676c2496276ebfa17a0759d))

## [0.1.7](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.6...katalyst-v0.1.7) (2025-10-06)


### Bug Fixes

* remove unused plugins ([4877252](https://github.com/bbasinsk/katalyst/commit/48772523364fe8efb132f3d1bfa686bf7140f976))
* specify jvm variants to avoid multiplatform resolution issue with gradle plugin ([d39f012](https://github.com/bbasinsk/katalyst/commit/d39f01229de9af48311d688666ef20e3d18737ef))
* tuple module warning ([21617f6](https://github.com/bbasinsk/katalyst/commit/21617f6a7f7fed1063ab98ab39885260acefb730))

## [0.1.6](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.5...katalyst-v0.1.6) (2025-10-06)


### Bug Fixes

* README.md ([9836420](https://github.com/bbasinsk/katalyst/commit/98364202b5e18e2bcd7fd84fd4ddbe383f5bd1f9))
* try bumping to java 21 ([593649a](https://github.com/bbasinsk/katalyst/commit/593649a0e6da7243912b3f1d6046e67068a3f40b))

## [0.1.5](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.4...katalyst-v0.1.5) (2025-10-05)


### Bug Fixes

* Build time OpenAPI ([#15](https://github.com/bbasinsk/katalyst/issues/15)) ([c2bb030](https://github.com/bbasinsk/katalyst/commit/c2bb030d707572a6ef77ce156951cbcf94cee98c))

## [0.1.4](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.3...katalyst-v0.1.4) (2025-09-21)


### Bug Fixes

* remove dupe test ([d91c41c](https://github.com/bbasinsk/katalyst/commit/d91c41c898e54c5b4f9e71c8003690c011af9acd))

## [0.1.3](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.2...katalyst-v0.1.3) (2025-09-21)


### Bug Fixes

* try to define *WithDiscriminator schemas ([#10](https://github.com/bbasinsk/katalyst/issues/10)) ([2ce855d](https://github.com/bbasinsk/katalyst/commit/2ce855de7c06a8f73d59d000bb280a96b3e1ef1b))

## [0.1.2](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.1...katalyst-v0.1.2) (2025-09-21)


### Bug Fixes

* move discriminator from child record to union object ([#8](https://github.com/bbasinsk/katalyst/issues/8)) ([a2e9a23](https://github.com/bbasinsk/katalyst/commit/a2e9a23ee2242817f941562c4b753bdf3460eedf))

## [0.1.1](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.1.0...katalyst-v0.1.1) (2025-09-05)


### Bug Fixes

* deploy after release ([#6](https://github.com/bbasinsk/katalyst/issues/6)) ([1ff1629](https://github.com/bbasinsk/katalyst/commit/1ff16299a6b14dc6fe47037049844cc6ed2852c0))

## [0.1.0](https://github.com/bbasinsk/katalyst/compare/katalyst-v0.0.77...katalyst-v0.1.0) (2025-09-04)


### Features

* tag groupings ([1f1afaa](https://github.com/bbasinsk/katalyst/commit/1f1afaa27f2ec81f0826081438ba25256a7d6753))
