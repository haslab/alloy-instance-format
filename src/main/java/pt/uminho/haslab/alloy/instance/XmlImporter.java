package pt.uminho.haslab.alloy.instance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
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

/** Converts Analyzer-generated XML into the shared JSON instance format. */
public final class XmlImporter {
    private XmlImporter() {}

    private static ObjectNode object() { return JsonNodeFactory.instance.objectNode(); }
    private static ArrayNode array() { return JsonNodeFactory.instance.arrayNode(); }
    private static void putInteger(ObjectNode node, String name, long value) {
        if (value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE) node.put(name, (int) value);
        else node.put(name, value);
    }
    private static IllegalArgumentException error(String message) { return new IllegalArgumentException(message); }
    private static String orEmpty(String value) { return value == null ? "" : value; }
    private static void flag(ObjectNode record, String name, String value) {
        if (value != null) record.put(name, value.equals("yes"));
    }
    private static void signatureFlags(Sig sig, ObjectNode record) {
        flag(record, "isBuiltin", sig.builtin);
        flag(record, "isAbstract", sig.isAbstract);
        flag(record, "isOne", sig.one);
        flag(record, "isLone", sig.lone);
        flag(record, "isSome", sig.some);
        flag(record, "isPrivate", sig.isPrivate);
        flag(record, "isMeta", sig.meta);
        flag(record, "isExact", sig.exact);
        flag(record, "isEnum", sig.isEnum);
        flag(record, "isVar", sig.isVar);
    }
    private static Map<String, Sig> signatureIds(Instance instance) {
        Map<String, Sig> signatures = new LinkedHashMap<>();
        for (Sig sig : instance.sigs) signatures.put(sig.id, sig);
        return signatures;
    }
    private static String resolve(Map<String, Sig> ids, String id) {
        return ids.get(id).label;
    }
    private static ObjectNode importSignature(Sig sig, Map<String, Sig> ids) {
        ObjectNode record = object().put("name", sig.label);
        if (sig.parents.isEmpty()) {
            if (sig.parentId != null) record.put("parent", resolve(ids, sig.parentId));
            else record.putNull("parent");
        } else {
            ArrayNode parents = record.putArray("parents");
            for (TypeRef type : sig.parents) parents.add(resolve(ids, type.id));
        }
        ArrayNode atoms = record.putArray("atoms");
        for (Atom atom : sig.atoms) atoms.add(atom.label);
        signatureFlags(sig, record);
        return record;
    }
    private static ObjectNode importRelation(Relation node, Map<String, Sig> ids, boolean field) {
        ObjectNode relation = object().put("name", node.label);
        if (field) relation.put("owner", resolve(ids, node.parentId));
        ArrayNode types = relation.putArray("types");
        for (Types alternative : node.types) {
            ArrayNode columns = types.addArray();
            for (TypeRef type : alternative.types) columns.add(resolve(ids, type.id));
        }
        ArrayNode atoms = relation.putArray("atoms");
        for (Tuple tuple : node.tuples) {
            ArrayNode values = atoms.addArray();
            for (Atom atom : tuple.atoms) values.add(atom.label);
        }
        flag(relation, "isPrivate", node.isPrivate);
        if (field) {
            flag(relation, "isMeta", node.meta);
            flag(relation, "isVar", node.isVar);
        }
        return relation;
    }
    private static ObjectNode importState(Instance instance, int maxIntegerAtoms) {
        Map<String, Sig> ids = signatureIds(instance);
        ObjectNode state = object();
        for (String kind : List.of("types", "sets", "rels", "skolems")) state.set(kind, array());
        for (Sig sig : instance.sigs) {
            ((ArrayNode) state.get(sig.parents.isEmpty() ? "types" : "sets")).add(importSignature(sig, ids));
        }
        // XML omits built-in atoms: reconstruct the signed Int domain from bitwidth
        // and seq/Int indices 0..maxseq-1 so JSON membership is explicit.
        int bitwidth = instance.bitwidth;
        long maxseq = instance.maxseq;
        long integerCount = bitwidth == 0 ? 0 : 1L << bitwidth;
        if (integerCount > maxIntegerAtoms) throw error("Integer domain exceeds maxIntegerAtoms (" + maxIntegerAtoms + ")");
        for (JsonNode sig : state.get("types")) if (sig.path("isBuiltin").asBoolean(false)) {
            if (sig.path("name").asText().equals("Int")) {
                ArrayNode atoms = ((ObjectNode) sig).putArray("atoms");
                for (long i = 0; i < integerCount; i++) atoms.add(Long.toString(i - integerCount / 2));
            }
            if (sig.path("name").asText().equals("seq/Int")) {
                ArrayNode atoms = ((ObjectNode) sig).putArray("atoms");
                for (long i = 0; i < maxseq; i++) atoms.add(Long.toString(i));
            }
        }
        Set<String> completed = new HashSet<>();
        for (JsonNode record : state.get("types")) fullMembership((ObjectNode) record, state.get("types"), completed);
        for (Relation field : instance.fields) ((ArrayNode) state.get("rels")).add(importRelation(field, ids, true));
        for (Relation skolem : instance.skolems) ((ArrayNode) state.get("skolems")).add(importRelation(skolem, ids, false));
        return state;
    }

    public static ObjectNode fromXml(String xml) { return fromXml(xml, 65536); }

    public static ObjectNode fromXml(String xml, int maxIntegerAtoms) {
        AlloyXml root = AlloyXmlCodec.read(xml);
        ArrayNode states = array();
        for (Instance instance : root.instances) states.add(importState(instance, maxIntegerAtoms));
        Instance first = root.instances.get(0);
        // maxtrace distinguishes static instances from one-state looping traces.
        boolean temporal = first.maxtrace >= 0;
        long loopLength = first.looplength;
        ObjectNode result = object();
        result.set("states", states);
        // Use emitted states, not reported tracelength: past-time evaluation can unroll the loop.
        putInteger(result, "loop", temporal ? states.size() - loopLength : -1);
        ObjectNode scope = result.putObject("scope");
        putInteger(scope, "bitwidth", first.bitwidth);
        putInteger(scope, "maxseq", first.maxseq);
        putInteger(scope, "mintrace", first.mintrace);
        putInteger(scope, "maxtrace", first.maxtrace);
        ObjectNode metadata = result.putObject("metadata");
        metadata.put("builddate", orEmpty(root.builddate));
        metadata.put("command", orEmpty(first.command));
        metadata.put("filename", orEmpty(first.filename));
        putInteger(metadata, "tracelength", first.tracelength);
        if (first.metamodel != null) metadata.put("metamodel", first.metamodel.equals("yes"));
        ObjectNode sources = metadata.putObject("sources");
        for (Source source : root.sources) {
            sources.put(source.filename, orEmpty(source.content));
        }
        return result;
    }

    /**
     * XML omits descendant atoms from primitive signatures. Restore full membership,
     * including univ, independently per state; subset memberships are copied unchanged.
     */
    private static JsonNode fullMembership(ObjectNode record, JsonNode types, Set<String> completed) {
        String name = record.get("name").asText();
        if (completed.contains(name)) return record.get("atoms");
        Set<JsonNode> atoms = new LinkedHashSet<>();
        record.get("atoms").forEach(atoms::add);
        for (JsonNode child : types) if (child.path("parent").isTextual() && child.get("parent").asText().equals(name)) {
            fullMembership((ObjectNode) child, types, completed).forEach(atoms::add);
        }
        ArrayNode values = record.putArray("atoms");
        atoms.forEach(values::add);
        completed.add(name);
        return values;
    }
}
