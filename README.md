# Alloy Instance Format

A shared JSON specification for exchanging Alloy instances and traces between
solvers, APIs, visualizers and other tools.

The [Alloy Analyzer](https://github.com/AlloyTools/org.alloytools.alloy) saves
instances in its native XML format. This project defines a separate JSON format
and provides XML ↔ JSON translators for interoperability; see the
[XML mapping and upstream references](docs/XML_MAPPING.md).

Specification version **0.1.0**, maintained in
[haslab/alloy-instance-format](https://github.com/haslab/alloy-instance-format).
The schema and semantic rules together define the contract. 

## Specification

- [JSON Schema](schema/alloy-instance.schema.json), using draft 2020-12.
- [Format semantics](docs/FORMAT.md), including rules beyond JSON Schema.
- [Validation](docs/VALIDATION.md): structural and semantic checks.
- [XML mapping](docs/XML_MAPPING.md): native Analyzer import/export conventions.
- [Conformance fixtures](fixtures/manifest.json), both valid and invalid.
- [Native XML examples](fixtures/xml/README.md), with source models, paired JSON
  and artifact provenance.

## Build and validate

Use JDK 17 or newer and Maven 3.9.11 or newer:

```sh
mvn verify
java -jar target/alloy-instance-format-0.1.0-cli.jar validate fixtures/valid/instance.json
```

The validator checks structure, references, full signature membership, field
owners, typing alternatives, tuples and trace structure. It does not modify
input, enforce optional metadata, solve models or certify model satisfaction.

## Java library and CLI

The build produces a library JAR and a self-contained executable `-cli.jar`.
The library uses Jackson for JSON and XML binding, NetworkNT for JSON Schema
validation, and Woodstox for XML reading/writing. It has no Alloy runtime dependency.

```java
var json = new com.fasterxml.jackson.databind.ObjectMapper();
var document = json.readTree(input);
var diagnostics = new pt.uminho.haslab.alloy.instance.FormatValidator().validate(document);
// An empty list means both structural and semantic validation passed.
```

Convert native Analyzer XML and JSON:

```sh
java -jar target/alloy-instance-format-0.1.0-cli.jar xml-to-json fixtures/xml/fields-overloaded.xml example.json
java -jar target/alloy-instance-format-0.1.0-cli.jar json-to-xml example.json example.xml
```

Omit the output filename to write to standard output. Conversion validates after
import and before export; existing output files are never overwritten. Generic
JSON instances may be valid but not representable in native XML; see
[XML mapping](docs/XML_MAPPING.md).

Library mapping methods are `XmlImporter.fromXml(String)` and
`XmlExporter.toXml(JsonNode)`; callers validate content explicitly. Optional
Analyzer-based checks are described with the [native examples](fixtures/xml/README.md).
Fixture maintenance is documented under [scripts/](scripts/README.md), outside the library and
public CLI. It requires a repository checkout; ordinary validation and conversion do not.

## Versioning and distribution

The initial distribution is a Git tag/release with schema, documentation and
Java artifacts. Maven coordinates are `pt.uminho.haslab:alloy-instance-format:0.1.0`;
no public Maven repository publication is implied. Use `mvn install` for local
Java development, or build from a reviewed Git tag.

MIT licensed; see [LICENSE](LICENSE).
