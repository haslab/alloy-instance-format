# Instance and trace documents — 0.1.0

This document and the [JSON Schema](../schema/alloy-instance.schema.json) jointly
define the format. The [fixture manifest](../fixtures/manifest.json) records
positive and negative conformance cases. Producers and consumers must implement
both the structural and semantic rules before claiming conformance.

## Document and states

```json
{
  "states": [{ "types": [], "sets": [], "rels": [] }],
  "loop": -1
}
```

`states` is a nonempty sequence. `loop: -1` means a non-trace instance and requires
exactly one state. A trace has `loop >= 0`, identifying the existing state reached
after its last state; therefore `loop < states.length`. A one-state loop is valid.
Every state explicitly contains `types`, `sets` and `rels` arrays.
An omitted `skolems` array means no skolems. Declarations and membership are
self-contained in each state; signature references are resolved within that state.
Skolem atom membership has the trace-wide exception described below.

## Types and subsets

- Primitive types have `{ name, parent, atoms }`; subsets have
  `{ name, parents, atoms }`, with optional declaration annotations.
- Signature names are unique across `types` and `sets` within each state; signature references contain these exact names.
- A primitive type has a required `parent`: another primitive type's name, or
  `null` for a root. Primitive types form an acyclic forest: zero or more roots
  are allowed, and every non-root type reaches a root through its parent chain.
  An empty `types` array represents an empty forest.
- Subsets (`sets`) have one or more parents, corresponding to declarations such
  as `sig S in A + B {}` or `sig S = A + B {}`. Their required nonempty `parents`
  arrays may reference primitive types or other subsets. Primitive signatures cannot extend subsets. 
  All parent references must resolve within the state, and the combined
  type/subset hierarchy must be acyclic.
- `atoms` lists full membership, including atoms belonging to child signatures.
  The same atom identifier denotes the same atom throughout the document.
  A child's atoms must belong to its parent; a subset's atoms must belong to
  the union of its parents. Membership is evaluated independently
  in each state and may change across a trace.
- No type names have special semantics. `univ`, `Int` and `seq/Int` are ordinary
  names to the format validator, not mandatory declarations or implicit domains.
  Every referenced signature must be declared with explicit membership. Scope
  annotations do not supply missing atoms. 
- Declaration annotations may include `isBuiltin`, `isAbstract`, `isOne`,
  `isLone`, `isSome`, `isPrivate`, `isMeta`, `isExact`, `isEnum` and `isVar`. Validators
  ignore these annotations: absence means unknown, not a recovered declaration.

## Relations

Fields have `{ name, owner, types, atoms }`:

```json
{
  "name": "r",
  "owner": "this/X",
  "types": [["this/A", "this/C"], ["this/B", "this/C"]],
  "atoms": [["A$0", "C$0"], ["B$0", "C$0"]]
}
```

This represents a field declared on a subset `X in A + B`. `owner` references
the declaring signature, independently of the expanded column typing. The pair
`(owner, name)` must be unique within a state's `rels`; field names alone need
not be unique. No other record refers to a field by an artificial ID.

`types` is a nonempty list of ordered column-type alternatives. Every alternative
has the same positive arity and references existing signatures. Keep all the
alternatives of one field in one record, including for an empty field.
The flat `types: ["A", "B"]` spelling is not supported.

`atoms` is an array of ordered tuples. Each tuple must match one **complete**
typing alternative, not a mixture of columns from different alternatives.
Its first atom must also belong to `owner`. Every tuple must have the same
length as the typing alternatives. Membership, parent and alternative
lists, and tuple sets contain no duplicates.

Fields can carry optional `isPrivate`, `isMeta` and `isVar` annotations, ignored
by validation. 

## Skolems and evaluated functions

`skolems` contains `{ name, types, atoms }` records, using the same typing
alternatives and tuple rules as fields, but without a required `owner`. Names
need not be unique: overloaded functions may have the same exported label.
Each record is independent; consumers must preserve all records rather than
indexing or merging them solely by name or typing. No other record references a skolem.
This includes witness bindings and the values of zero-argument functions;
an optional `isPrivate` annotation is retained without constraining validation.

Temporal witnesses may refer to atoms absent from the current state.
Their typing is checked against membership accumulated
over the whole trace. Ordinary field tuples are always checked against current
state membership. 

## Optional metadata and extensions

Top-level `scope` may record `bitwidth`, `maxseq`, `mintrace` and `maxtrace`.
Optional top-level `metadata` may retain provenance such as `builddate`,
`command`, `filename`, `sources`, `tracelength` and `metamodel`. Sources can be
represented as a filename-to-content object. These are suggested annotation
names, not required content or validation constraints. Unknown annotations,
their value shapes and inconsistencies with declaration flags or reported
trace lengths do not affect instance validation. Validators do not coerce,
remove or synthesize annotations.

`states` and `loop` are content, not annotations: an invalid loop reference is
still rejected. A metamodel annotation does not bypass content requirements or
certify declaration-only model semantics. 

## Validation boundaries

JSON Schema checks required fields, value shapes, nonempty identifiers and
typing alternatives, and duplicate memberships, parent references, alternatives
and tuples. It also checks the single-state requirement when `loop: -1`.
Semantic validation checks loop bounds, signature and field uniqueness, resolved references,
acyclic hierarchy, parent membership, field ownership, tuple arity and
tuple membership. Field tuples use current-state membership; skolem tuples use
membership accumulated over the trace. Both stages are needed for conformance.
The shared validator reports errors without modifying input.

These checks are not an Alloy model checker or satisfiability proof. They do not
enforce facts, multiplicities, abstractness, exactness or mutability constraints.
All such declaration annotations are ignored for validation, even if they appear
inconsistent with the content. Producers remain responsible for faithful output.

See [Validation](VALIDATION.md) for the reference validation implementation and
commands, and [XML mapping](XML_MAPPING.md) for Analyzer interoperability.
