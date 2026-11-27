# Validation

The [format specification](FORMAT.md) and
[JSON Schema](../schema/alloy-instance.schema.json) define the contract.
The Java reference implementation checks it in two stages, without solving
Alloy models, rewriting input, or enforcing optional annotations.

## Structural validation

[FormatValidator](../src/main/java/pt/uminho/haslab/alloy/instance/FormatValidator.java)
loads the schema bundled in the library and uses NetworkNT's JSON Schema
draft 2020-12 implementation. Required properties, value shapes, nonempty
identifiers and typing alternatives, duplicate list elements, and the
single-state rule for `loop: -1` are checked here.

## Semantic validation

If structural validation succeeds, a typed, immutable
[instance model](../src/main/java/pt/uminho/haslab/alloy/instance/InstanceDocument.java)
provides a content view for handwritten Java checks:

- Signature-name and `(owner, name)` field uniqueness; skolem names may repeat.
- Parent, owner and column-type reference resolution in each state.
- Acyclic type/subset hierarchy and primitive-parent restrictions.
- Child/subset membership contained in its parent or parents' union.
- Equal typing-alternative and tuple lengths, complete alternative matching,
  and first-column membership in the field's owner.
- Loop target bounds.
- Current-state membership for fields; trace-wide membership for skolems.

The checks use declaration maps, membership sets and hierarchy traversal. They
neither infer missing types nor enforce model facts, scopes, multiplicities or
mutability annotations. 

## Use

With JDK 17 or newer and Maven 3.9.11 or newer:

```sh
mvn verify
java -jar target/alloy-instance-format-0.1.0-cli.jar validate fixtures/valid/instance.json
```

Library callers use `FormatValidator.validate(JsonNode)` for both stages or
`validateStructure(JsonNode)` for structural checks only. Both return a list of
[Diagnostic](../src/main/java/pt/uminho/haslab/alloy/instance/Diagnostic.java) records with
`stage`, JSON Pointer `path`, and `message`; an empty list means success. Stages
are `schema` and `semantic`. Structure errors prevent semantic checks.

The CLI returns 0 for success, 1 for invalid content or an operational error,
and 2 for invalid command usage. Diagnostics go to standard error.
