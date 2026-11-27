# Testing and fixture maintenance

Run from the repository root with JDK 17+ and Maven:

```sh
mvn clean verify
```

Three test files check JSON fixture validity, native XML fixture features and
source consistency, and paired XML↔JSON conversion round trips.
The suite uses committed fixtures: it does not download the Analyzer or solve models.

- [JsonFixtureTest](../src/test/java/pt/uminho/haslab/alloy/instance/JsonFixtureTest.java)
  checks valid/invalid JSON against the expected results in the manifest.
- [XmlFixtureTest](../src/test/java/pt/uminho/haslab/alloy/instance/XmlFixtureTest.java)
  checks native XML features, references and embedded ALS sources.
- [XmlTranslationTest](../src/test/java/pt/uminho/haslab/alloy/instance/XmlTranslationTest.java)
  checks paired JSON and XML↔JSON round trips, ignoring irrelevant ordering
  and native trace-length normalization.

## Regenerate native fixtures

Download the Analyzer JAR identified by the [fixture manifest](../fixtures/xml/manifest.json)
and set `ALLOY_JAR` to its absolute path. The wrapper checks the pinned SHA-256
before invoking it; no script downloads dependencies.

```sh
mvn package -DskipTests
export ALLOY_JAR=/absolute/path/to/org.alloytools.alloy.dist.jar
java -cp target/alloy-instance-format-0.1.0-cli.jar scripts/FixtureTools.java fixtures-xml "$ALLOY_JAR"
java -cp target/alloy-instance-format-0.1.0-cli.jar scripts/FixtureTools.java fixtures-json
mvn verify
java -cp target/alloy-instance-format-0.1.0-cli.jar scripts/FixtureTools.java check-xml-native "$ALLOY_JAR"
```

- `fixtures-xml` solves the first command of each listed model using SAT4J and
  skolem depth 2, writes native XML, and reads it back with the Analyzer. It checks
  signatures, field tuples, and trace/loop structure against the solved instance.
- `fixtures-json` imports and validates each listed XML, writing paired JSON.
- `check-xml-native` imports XML into JSON, exports temporary XML, and compares
  both through the Analyzer reader: signature, field and skolem tuples,
  accessible declaration typing/flags/hierarchy, and trace/loop structure.
  It does not solve models. 

For an independent native-reader check without regeneration, run only the
`check-xml-native` command after building. It leaves committed fixtures unchanged.

Generation intentionally overwrites listed outputs and is not transactional:
a later failure may leave earlier fixtures updated. Review all generated changes.
Model solutions and atom ordering can differ between runs. A model must parse
and have a satisfiable first command. The manifest defines the inventory; adding
a fixture requires its model, manifest entry, and feature assertions in the tests.

All wrapper commands accept an optional final project-directory argument,
defaulting to the working directory. Exit codes are `0` for success, `1` for
failure, and `2` for incorrect usage. Native checking writes only temporary files
and removes them afterward. The native reader does not retain every XML detail
(for example, skolem flags and original subset column spelling); ordinary
translation tests check XML/JSON preservation separately. Sources and other
provenance annotations are not compared by the native checker.

## Individual native programs

For focused investigation, the two native programs can run directly:

```sh
java -cp "$ALLOY_JAR" scripts/GenerateXmlFixtures.java fixtures/xml skolems-funs-past
java -cp "$ALLOY_JAR" scripts/CheckXmlRoundtrip.java original.xml exported.xml
```

The generator expects `models/<name>.als` under its supplied XML directory and
overwrites `<name>.xml`. The checker accepts one or more original/exported pairs.
Direct invocation bypasses the wrapper's checksum verification.

These are repository development tools, excluded from the library and CLI JARs.
Use the [public conversion CLI](../docs/XML_MAPPING.md#usage) for ordinary files.
