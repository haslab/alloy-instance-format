package pt.uminho.haslab.alloy.instance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import pt.uminho.haslab.alloy.instance.xml.AlloyXml;
import pt.uminho.haslab.alloy.instance.xml.AlloyXml.Atom;
import pt.uminho.haslab.alloy.instance.xml.AlloyXml.Instance;
import pt.uminho.haslab.alloy.instance.xml.AlloyXml.Relation;
import pt.uminho.haslab.alloy.instance.xml.AlloyXml.Sig;
import pt.uminho.haslab.alloy.instance.xml.AlloyXml.Source;
import pt.uminho.haslab.alloy.instance.xml.AlloyXml.Tuple;
import pt.uminho.haslab.alloy.instance.xml.AlloyXml.TypeRef;
import pt.uminho.haslab.alloy.instance.xml.AlloyXml.Types;
import pt.uminho.haslab.alloy.instance.xml.AlloyXmlCodec;

/** Converts validated generic JSON instances into representable Analyzer XML. */
public final class XmlExporter {
    private XmlExporter() {}

    private static final List<String> BUILTINS = List.of("univ", "Int", "seq/Int", "String");

    private static ObjectNode object() { return JsonNodeFactory.instance.objectNode(); }
    private static ArrayNode array() { return JsonNodeFactory.instance.arrayNode(); }
    private static IllegalArgumentException error(String message) { return new IllegalArgumentException(message); }

    private static String exportFlag(JsonNode record, String name) {
        return record.path(name).isBoolean() && record.get(name).booleanValue() ? "yes" : null;
    }
    private static void signatureFlags(JsonNode record, Sig sig) {
        sig.isAbstract = exportFlag(record, "isAbstract");
        sig.one = exportFlag(record, "isOne");
        sig.lone = exportFlag(record, "isLone");
        sig.some = exportFlag(record, "isSome");
        sig.isPrivate = exportFlag(record, "isPrivate");
        sig.meta = exportFlag(record, "isMeta");
        sig.exact = exportFlag(record, "isExact");
        sig.isEnum = exportFlag(record, "isEnum");
        sig.isVar = exportFlag(record, "isVar");
    }
    private static boolean sameSet(JsonNode left, List<String> right) {
        Set<String> values = new HashSet<>(right);
        if (left.size() != right.size()) return false;
        for (JsonNode value : left) if (!value.isTextual() || !values.contains(value.asText())) return false;
        return true;
    }
    private record Bounds(int bitwidth, int maxseq, Set<String> strings) {}
    /** Derive native bounds from explicit membership, not scope annotations;
     * reject built-in domains/hierarchies that native XML cannot represent. */
    private static Bounds nativeBounds(JsonNode state) {
        Map<String, JsonNode> signatures = new HashMap<>();
        for (JsonNode sig : state.path("types")) signatures.putIfAbsent(sig.path("name").asText(), sig);
        for (String name : BUILTINS) if (!signatures.containsKey(name)) throw error("XML export requires explicit built-in signature: " + name);
        JsonNode integers = signatures.get("Int").path("atoms");
        int count = integers.size();
        int bitwidth = count == 0 ? 0 : 31 - Integer.numberOfLeadingZeros(count);
        List<String> domain = new ArrayList<>();
        for (int i = 0; i < count; i++) domain.add(Integer.toString(i - count / 2));
        if ((count != 0 && (bitwidth < 1 || bitwidth > 30 || (1L << bitwidth) != count)) || !sameSet(integers, domain)) {
            throw error("Int membership must be a complete signed bitwidth domain for XML export");
        }
        JsonNode indices = signatures.get("seq/Int").path("atoms");
        List<String> sequence = new ArrayList<>();
        for (int i = 0; i < indices.size(); i++) sequence.add(Integer.toString(i));
        if (!sameSet(indices, sequence)) throw error("seq/Int membership must be a contiguous range starting at zero");
        if (indices.size() > Math.max(0, count / 2 - 1)) {
            throw error("seq/Int membership exceeds the maximum sequence length for integer bitwidth " + bitwidth);
        }
        if (!signatures.get("univ").path("parent").isNull() || !parentIs(signatures.get("Int"), "univ")
            || !parentIs(signatures.get("String"), "univ") || !parentIs(signatures.get("seq/Int"), "Int")) {
            throw error("Built-in hierarchy cannot be represented in Analyzer XML");
        }
        for (JsonNode sig : state.path("types")) if (!BUILTINS.contains(sig.path("name").asText())) {
            if (sig.path("parent").isNull()) throw error("Only univ may be a primitive root in Analyzer XML");
            if (List.of("Int", "seq/Int", "String").contains(sig.path("parent").asText())) throw error("Analyzer XML cannot represent primitive extensions of built-in domains");
        }
        Set<String> universe = new LinkedHashSet<>();
        for (JsonNode sig : state.path("types")) if (parentIs(sig, "univ")) for (JsonNode atom : sig.path("atoms")) universe.add(atom.asText());
        if (!sameSet(signatures.get("univ").path("atoms"), new ArrayList<>(universe))) throw error("univ contains atoms not accounted for by top-level signatures");
        Set<String> strings = new HashSet<>();
        signatures.get("String").path("atoms").forEach(atom -> strings.add(atom.asText()));
        return new Bounds(bitwidth, indices.size(), Set.copyOf(strings));
    }
    private static boolean parentIs(JsonNode sig, String name) { return sig.path("parent").isTextual() && sig.get("parent").asText().equals(name); }
    private static ArrayNode sorted(List<JsonNode> nodes) {
        nodes.sort(Comparator.comparing(JsonNode::toString));
        ArrayNode result = array();
        nodes.forEach(result::add);
        return result;
    }
    private static JsonNode declarationShape(JsonNode state) {
        List<JsonNode> sigs = new ArrayList<>(), rels = new ArrayList<>(), skolems = new ArrayList<>();
        for (JsonNode sig : state.path("types")) sigs.add(array().add("type").add(sig.get("name")).add(sig.get("parent")));
        for (JsonNode sig : state.path("sets")) {
            List<JsonNode> parents = new ArrayList<>();
            sig.path("parents").forEach(parents::add);
            sigs.add(array().add("set").add(sig.get("name")).add(sorted(parents)));
        }
        for (JsonNode rel : state.path("rels")) rels.add(array().add(rel.get("owner")).add(rel.get("name")).add(arity(rel)));
        for (JsonNode rel : state.path("skolems")) skolems.add(skolemShape(rel));
        ObjectNode result = object();
        result.set("sigs", sorted(sigs)); result.set("rels", sorted(rels)); result.set("skolems", sorted(skolems));
        return result;
    }
    private static int arity(JsonNode rel) {
        JsonNode first = rel.path("types").path(0);
        if (!first.isArray()) throw error("Relation requires a type alternative");
        return first.size();
    }
    private static JsonNode skolemShape(JsonNode record) {
        List<JsonNode> alternatives = new ArrayList<>();
        record.path("types").forEach(alternatives::add);
        return array().add(record.get("name")).add(sorted(alternatives));
    }
    private static String idFor(Map<List<String>, String> ids, String... key) {
        return ids.computeIfAbsent(List.of(key), ignored -> Integer.toString(ids.size()));
    }
    private static String sigId(Map<List<String>, String> ids, List<JsonNode> sigs, String name) {
        if (sigs.stream().noneMatch(sig -> sig.path("name").asText().equals(name))) throw error("Unknown signature: " + name);
        return idFor(ids, "sig", name);
    }
    private static String textOrEmpty(JsonNode node) { return node.isTextual() ? node.textValue() : ""; }
    private static long traceScope(JsonNode scope, String name, boolean temporal, int count) {
        JsonNode value = scope.path(name);
        return temporal && value.isNumber() && value.canConvertToLong() && value.asDouble() == value.longValue()
            && value.longValue() > 0 && value.longValue() <= Integer.MAX_VALUE ? value.longValue() : temporal ? count : -1;
    }

    /** Export validated generic JSON, checking native XML representability separately. */
    public static String toXml(JsonNode document) {
        JsonNode states = document == null ? JsonNodeFactory.instance.missingNode() : document.path("states");
        JsonNode loopNode = document == null ? JsonNodeFactory.instance.missingNode() : document.path("loop");
        if (!states.isArray() || states.isEmpty() || !loopNode.isNumber() || !loopNode.canConvertToInt()
            || loopNode.asDouble() != loopNode.intValue() || loopNode.intValue() < -1 || loopNode.intValue() >= states.size()
            || (loopNode.intValue() == -1 && states.size() != 1)) throw error("Invalid instance/trace structure");
        int loop = loopNode.intValue(), count = states.size();
        boolean temporal = loop >= 0;
        JsonNode metadata = document.path("metadata"), scope = document.path("scope");
        Bounds bounds = nativeBounds(states.get(0));
        Map<List<String>, String> ids = new LinkedHashMap<>();
        JsonNode shape = declarationShape(states.get(0));
        AlloyXml xml = new AlloyXml();
        xml.builddate = textOrEmpty(metadata.path("builddate"));
        for (JsonNode state : states) {
            if (!nativeBounds(state).equals(bounds)) throw error("Built-in domains must be constant across XML trace states");
            if (!declarationShape(state).equals(shape)) throw error("Analyzer XML requires consistent declarations across trace states");
            Instance instance = new Instance();
            instance.bitwidth = bounds.bitwidth();
            instance.maxseq = bounds.maxseq();
            instance.mintrace = traceScope(scope, "mintrace", temporal, count);
            instance.maxtrace = traceScope(scope, "maxtrace", temporal, count);
            instance.command = textOrEmpty(metadata.path("command"));
            instance.filename = textOrEmpty(metadata.path("filename"));
            // Preserve every explicit state, including past-time unrollings;
            // normalize native trace length and express the loop as its length.
            instance.tracelength = count;
            instance.looplength = temporal ? count - loop : 1;
            instance.metamodel = exportFlag(metadata, "metamodel");
            List<JsonNode> sigs = new ArrayList<>();
            state.path("types").forEach(sigs::add); state.path("sets").forEach(sigs::add);
            for (JsonNode sig : sigs) idFor(ids, "sig", sig.path("name").asText());
            for (String kind : List.of("types", "sets")) for (JsonNode sig : state.path(kind)) {
                instance.sigs.add(exportSignature(sig, kind.equals("types"), state, ids, sigs));
            }
            for (JsonNode relation : state.path("rels")) instance.fields.add(exportRelation(relation, true, ids, sigs, 0));
            // Labels are not identities. Keep every occurrence, including equal
            // names/types, with distinct XML-local IDs stable under reordering
            // of differently typed declarations between states.
            Map<JsonNode, Integer> occurrences = new HashMap<>();
            for (JsonNode relation : state.path("skolems")) {
                int occurrence = occurrences.merge(skolemShape(relation), 1, Integer::sum) - 1;
                instance.skolems.add(exportRelation(relation, false, ids, sigs, occurrence));
            }
            xml.instances.add(instance);
        }
        JsonNode sources = metadata.path("sources");
        if (sources.isObject()) sources.properties().forEach(entry -> {
            if (entry.getValue().isTextual()) {
                Source source = new Source();
                source.filename = entry.getKey();
                source.content = entry.getValue().textValue();
                xml.sources.add(source);
            }
        });
        return AlloyXmlCodec.write(xml);
    }

    /** Reverse JSON's full membership expansion: primitive XML signatures omit
     * child atoms, subsets retain all atoms, and native integer/universe lists are implicit. */
    private static Sig exportSignature(JsonNode record, boolean primitive, JsonNode state,
            Map<List<String>, String> ids, List<JsonNode> sigs) {
        String name = record.path("name").asText();
        Sig sig = new Sig();
        sig.label = name;
        sig.id = sigId(ids, sigs, name);
        if (primitive && !record.path("parent").isNull()) sig.parentId = sigId(ids, sigs, record.path("parent").asText());
        signatureFlags(record, sig);
        if (BUILTINS.contains(name)) sig.builtin = "yes";
        Set<String> inherited = new HashSet<>();
        if (primitive) for (JsonNode child : state.path("types")) if (parentIs(child, name)) {
            for (JsonNode atom : child.path("atoms")) inherited.add(atom.asText());
        }
        if (!List.of("univ", "Int", "seq/Int").contains(name)) for (JsonNode atom : record.path("atoms")) {
            if (!inherited.contains(atom.asText())) sig.atoms.add(new Atom(atom.asText()));
        }
        if (!primitive) for (JsonNode parent : record.path("parents")) sig.parents.add(new TypeRef(sigId(ids, sigs, parent.asText())));
        return sig;
    }

    /** Preserve tuples and grouped typing, replacing signature names with XML IDs.
     * A field's declaring owner is independent of its expanded column types. */
    private static Relation exportRelation(JsonNode record, boolean field,
            Map<List<String>, String> ids, List<JsonNode> sigs, int occurrence) {
        if (field && arity(record) < 2) throw error("Analyzer XML fields must have arity at least two");
        String name = record.path("name").asText(), owner = record.path("owner").asText();
        if (field && BUILTINS.contains(owner)) throw error("Analyzer XML built-in signatures cannot own fields: " + owner);
        Relation relation = new Relation();
        relation.label = name;
        relation.id = field ? idFor(ids, "field", owner, name)
                : idFor(ids, "skolem", skolemShape(record).toString(), Integer.toString(occurrence));
        if (field) relation.parentId = sigId(ids, sigs, owner);
        relation.isPrivate = exportFlag(record, "isPrivate");
        if (field) {
            relation.meta = exportFlag(record, "isMeta");
            relation.isVar = exportFlag(record, "isVar");
        }
        for (JsonNode values : record.path("atoms")) {
            Tuple tuple = new Tuple();
            for (JsonNode atom : values) tuple.atoms.add(new Atom(atom.asText()));
            relation.tuples.add(tuple);
        }
        for (JsonNode alternative : record.path("types")) {
            Types types = new Types();
            for (JsonNode nameNode : alternative) types.types.add(new TypeRef(sigId(ids, sigs, nameNode.asText())));
            relation.types.add(types);
        }
        return relation;
    }
}
