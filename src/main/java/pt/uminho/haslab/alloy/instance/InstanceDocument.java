package pt.uminho.haslab.alloy.instance;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Typed semantic view of a structurally valid document. Raw nodes retain all
 * annotations and are the original input nodes; consumers must not mutate them
 * while using this view. Lists of semantic values are immutable snapshots.
 */
public record InstanceDocument(List<State> states, BigInteger loop, JsonNode raw) {
    public sealed interface Signature permits Type, Subset {
        String name();
        List<String> atoms();
        List<String> parents();
        JsonNode raw();
    }

    public record Type(String name, String parent, List<String> atoms, JsonNode raw)
            implements Signature {
        @Override public List<String> parents() {
            return parent == null ? List.of() : List.of(parent);
        }
    }

    public record Subset(String name, List<String> parents, List<String> atoms, JsonNode raw)
            implements Signature {}

    public sealed interface Relation permits Field, Skolem {
        String name();
        List<List<String>> types();
        List<List<String>> atoms();
        JsonNode raw();
    }

    public record Field(String name, String owner, List<List<String>> types,
                        List<List<String>> atoms, JsonNode raw) implements Relation {}

    public record Skolem(String name, List<List<String>> types,
                         List<List<String>> atoms, JsonNode raw) implements Relation {}

    public record State(List<Type> types, List<Subset> sets, List<Field> rels,
                        List<Skolem> skolems, JsonNode raw) {
        public List<Signature> signatures() {
            List<Signature> result = new ArrayList<>(types);
            result.addAll(sets);
            return result;
        }
    }

    // Only called after schema validation; this is not a permissive deserializer.
    static InstanceDocument fromValidated(JsonNode document) {
        return new InstanceDocument(map(document.get("states"), state -> new State(
                map(state.get("types"), node -> new Type(node.get("name").textValue(),
                        node.get("parent").isNull() ? null : node.get("parent").textValue(),
                        strings(node.get("atoms")), node)),
                map(state.get("sets"), node -> new Subset(node.get("name").textValue(),
                        strings(node.get("parents")), strings(node.get("atoms")), node)),
                map(state.get("rels"), node -> new Field(node.get("name").textValue(),
                        node.get("owner").textValue(), tuples(node.get("types")),
                        tuples(node.get("atoms")), node)),
                map(state.get("skolems"), node -> new Skolem(node.get("name").textValue(),
                        tuples(node.get("types")), tuples(node.get("atoms")), node)), state)),
                document.get("loop").decimalValue().toBigIntegerExact(), document);
    }

    private static List<String> strings(JsonNode node) {
        return map(node, JsonNode::textValue);
    }

    private static List<List<String>> tuples(JsonNode node) {
        return map(node, InstanceDocument::strings);
    }

    private static <T> List<T> map(JsonNode array, Function<JsonNode, T> convert) {
        if (array == null) return List.of();
        List<T> result = new ArrayList<>(array.size());
        array.forEach(node -> result.add(convert.apply(node)));
        return result;
    }
}
