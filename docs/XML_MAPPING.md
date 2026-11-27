# Native Analyzer XML mapping

The reference translators map the Analyzer's native XML to the
[JSON format](FORMAT.md). Native XML has Alloy-specific conventions that do not
constrain generic JSON validity.

## Upstream format

The original XML format belongs to the
[Alloy Analyzer / AlloyTools project](https://github.com/AlloyTools/org.alloytools.alloy),
not this specification. The upstream implementation references are
[A4SolutionWriter](https://github.com/AlloyTools/org.alloytools.alloy/blob/v6.2.0/org.alloytools.alloy.core/src/main/java/edu/mit/csail/sdg/translator/A4SolutionWriter.java)
for serialization and
[A4SolutionReader](https://github.com/AlloyTools/org.alloytools.alloy/blob/v6.2.0/org.alloytools.alloy.core/src/main/java/edu/mit/csail/sdg/translator/A4SolutionReader.java)
for interpretation. These links target Alloy 6.2.0, the version used to generate
the [native XML fixtures](../fixtures/xml/README.md). The rules below describe
translation between that native format and this project's JSON representation.

## Usage

Build with JDK 17+ and Maven, then convert using the self-contained CLI:

```sh
mvn package -DskipTests
java -jar target/alloy-instance-format-0.1.0-cli.jar xml-to-json input.xml output.json
java -jar target/alloy-instance-format-0.1.0-cli.jar json-to-xml output.json output.xml
```

Omit the output path to write to standard output. Output files must not already
exist. The CLI validates JSON after import and before export. Exit codes are
`0` for success, `1` for invalid content or an I/O/conversion error, and `2` for
incorrect command usage.

Java callers use the library directly, without an Analyzer dependency:

```java
JsonNode document = XmlImporter.fromXml(Files.readString(Path.of("input.xml")));
var diagnostics = new FormatValidator().validate(document);
if (!diagnostics.isEmpty()) throw new IllegalArgumentException(diagnostics.toString());
String xml = XmlExporter.toXml(document);
```

These classes are in `pt.uminho.haslab.alloy.instance`; `JsonNode` is Jackson's JSON
tree type. Library callers validate explicitly, including before exporting
documents obtained elsewhere.

## Mapping

- Resolve XML signature IDs to their signature labels on import, retaining any
  module qualification; assign XML-local IDs on export. A primitive signature's
  `parentID` becomes `parent` (or `null` when absent); a subset's `<type>` references
  become its `parents` list. Resolve each field's `parentID` to `owner`, including
  subset owners.
- Each XML `<types>` group becomes one entry in `types`; do not split fields.
- XML primitive signatures list only atoms not listed under their children.
  Import reconstructs full membership; export removes inherited duplicates.
  XML also omits explicit `univ`, `Int` and `seq/Int` atom lists: importing them
  requires reconstruction from the XML content and its integer/sequence bounds.
  Once imported, JSON content is explicit and validation does not use scopes.
- Preserve signature flags as the corresponding `is...` annotations. Preserve
  fields and skolems separately, including empty typed records.
  Skolem labels may repeat: import keeps every record without renaming;
  export assigns a distinct XML-local ID to each occurrence. Native export
  requires the same multiset of skolem names and typing alternatives across states.
- Convert temporal loop information to an actual index in `states`. Do not
  assume that reported `tracelength` equals the number of emitted XML instances:
  past-time function evaluation can cause additional loop unrollings. For temporal
  XML, `loop` is the emitted state count minus `looplength`; static XML maps to
  `loop: -1`. Export derives native trace and loop lengths from `states` and `loop`.
- Optional XML build, command, filename, source and metamodel information may
  be retained as metadata without introducing instance validity constraints.

## Export restrictions

Native export requires explicit `univ`, `Int`, `seq/Int` and `String` signatures
with the native hierarchy, complete integer/sequence domains, and universe
membership covered by its top-level children. It also requires stable signature
hierarchies, declaration identities and column counts across states, constant
built-in domains, and fields with at least two columns.
Built-ins cannot own fields, sequence length must fit the signed integer domain,
and `String` membership must remain constant across states. Unusable temporal
scope annotations (including values outside Java's integer range) fall back to
the emitted state count; scopes never override atom membership.

Generic JSON validation imposes none of these XML-specific restrictions. Valid
JSON content is not automatically representable in native XML, and arbitrary
JSON annotations are not preserved by that format.

## Implementation and checks

The [native examples](../fixtures/xml/README.md) provide source evidence and
paired JSON fixtures. The
[Java importer](../src/main/java/pt/uminho/haslab/alloy/instance/XmlImporter.java) and
[exporter](../src/main/java/pt/uminho/haslab/alloy/instance/XmlExporter.java)
implement this mapping, with semantic round-trip tests and an optional check using the
pinned Analyzer's own XML reader.

XML I/O is separate from the semantic conversion:

- [AlloyXml](../src/main/java/pt/uminho/haslab/alloy/instance/xml/AlloyXml.java)
  models native elements, attributes and repeated collections as typed Java objects.
- [AlloyXmlCodec](../src/main/java/pt/uminho/haslab/alloy/instance/xml/AlloyXmlCodec.java)
  uses Jackson XML with Woodstox for parsing, binding, serialization and escaping.
- The importer and exporter map those objects to/from the shared JSON model, resolving
  signature IDs, reconstructing membership and interpreting scopes and loops.

The library API expects callers to [validate content](VALIDATION.md); the
repository conversion CLI validates after import and before export. 

Import assumes XML produced by the Alloy Analyzer. The translator does not revalidate 
declaration uniqueness, signature references, hierarchy or loop bounds guaranteed by 
the Analyzer. Export restrictions still apply because valid generic JSON need not be
representable as native Analyzer XML.
