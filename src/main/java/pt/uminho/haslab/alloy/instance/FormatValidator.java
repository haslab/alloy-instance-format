package pt.uminho.haslab.alloy.instance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.path.PathType;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import pt.uminho.haslab.alloy.instance.InstanceDocument.*;

/** Validates the shared instance contract without rewriting the supplied JSON. */
public final class FormatValidator {
    private static final Schema SCHEMA = loadSchema();

    public FormatValidator() {}

    private static Schema loadSchema() {
        try (InputStream input = FormatValidator.class.getResourceAsStream(
                "/schema/alloy-instance.schema.json")) {
            if (input == null) throw new IllegalStateException("Bundled instance schema is missing");
            SchemaRegistry registry = SchemaRegistry.withDefaultDialect(
                    SpecificationVersion.DRAFT_2020_12, builder -> builder
                            .schemaRegistryConfig(SchemaRegistryConfig.builder()
                                    .pathType(PathType.JSON_POINTER).build())
                            // Resolve bundled references without fetching external resources.
                            .schemaLoader(loader -> loader.fetchRemoteResources(false)));
            Schema schema = registry.getSchema(input);
            schema.initializeValidators();
            return schema;
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read bundled instance schema", exception);
        }
    }

    /** Returns schema diagnostics only; an empty list means structurally valid. */
    public List<Diagnostic> validateStructure(JsonNode document) {
        return SCHEMA.validate(document == null ? NullNode.getInstance() : document).stream()
                .map(error -> {
                    String path = error.getInstanceLocation().toString();
                    return new Diagnostic("schema", path.isEmpty() ? "/" : path, error.getMessage());
                }).toList();
    }

    /** Performs semantic validation only when structural validation succeeds. */
    public List<Diagnostic> validate(JsonNode document) {
        List<Diagnostic> structural = validateStructure(document);
        if (!structural.isEmpty()) return structural;
        InstanceDocument instance = InstanceDocument.fromValidated(document);
        List<Diagnostic> errors = new ArrayList<>();
        if (instance.loop().compareTo(BigInteger.valueOf(instance.states().size())) >= 0) {
            report(errors, "/loop", "Loop must refer to an existing state");
        }
        Map<String, Set<String>> traceMembership = new HashMap<>();
        for (State state : instance.states()) {
            for (Signature sig : state.signatures()) {
                traceMembership.computeIfAbsent(sig.name(), ignored -> new HashSet<>()).addAll(sig.atoms());
            }
        }
        for (int i = 0; i < instance.states().size(); i++) {
            validateState(instance.states().get(i), "/states/" + i, traceMembership, errors);
        }
        return List.copyOf(errors);
    }

    private static void validateState(State state, String base,
            Map<String, Set<String>> traceMembership, List<Diagnostic> errors) {
        Map<String, Signature> signatures = indexSignatures(state, base, errors);
        Map<String, Set<String>> membership = indexMembership(signatures);
        validateHierarchy(signatures, base, errors);
        validateSignatures(state, base, signatures, membership, errors);
        validateRelations(state.rels(), base + "/rels", signatures, membership, membership, errors);
        validateRelations(state.skolems(), base + "/skolems", signatures, membership, traceMembership, errors);
    }

    private static Map<String, Signature> indexSignatures(State state, String base, List<Diagnostic> errors) {
        Map<String, Signature> signatures = new LinkedHashMap<>();
        List<Signature> ordered = state.signatures();
        for (int i = 0; i < ordered.size(); i++) {
            Signature sig = ordered.get(i);
            String path = signaturePath(base, state, i);
            if (signatures.containsKey(sig.name())) {
                report(errors, path + "/name", "Signature names must be unique within a state");
            }
            signatures.put(sig.name(), sig);
        }
        return signatures;
    }

    private static Map<String, Set<String>> indexMembership(Map<String, Signature> signatures) {
        Map<String, Set<String>> membership = new HashMap<>();
        signatures.forEach((name, sig) -> membership.put(name, new HashSet<>(sig.atoms())));
        return membership;
    }

    private static void validateHierarchy(Map<String, Signature> signatures, String base, List<Diagnostic> errors) {
        Set<String> visited = new HashSet<>();
        Set<String> visiting = new HashSet<>();
        for (String name : signatures.keySet()) visit(name, signatures, visited, visiting, base, errors);
    }

    private static void validateSignatures(State state, String base,
            Map<String, Signature> signatures, Map<String, Set<String>> membership, List<Diagnostic> errors) {
        Set<String> primitiveNames = new HashSet<>();
        state.types().forEach(sig -> primitiveNames.add(sig.name()));
        List<Signature> ordered = state.signatures();
        for (int i = 0; i < ordered.size(); i++) {
            Signature sig = ordered.get(i);
            String path = signaturePath(base, state, i);
            validateParentReferences(sig, path, signatures, primitiveNames, errors);
            validateParentMembership(sig, path, membership, errors);
        }
    }

    private static void validateParentReferences(Signature sig, String path,
            Map<String, Signature> signatures, Set<String> primitiveNames, List<Diagnostic> errors) {
        List<String> parents = sig.parents();
        for (int p = 0; p < parents.size(); p++) {
            String parent = parents.get(p);
            String parentPath = path + (sig instanceof Type ? "/parent" : "/parents/" + p);
            if (!signatures.containsKey(parent)) {
                report(errors, parentPath, "Parent signature must exist in this state");
            } else if (sig instanceof Type && !primitiveNames.contains(parent)) {
                report(errors, parentPath, "A primitive signature cannot extend a subset");
            }
        }
    }

    private static void validateParentMembership(Signature sig, String path,
            Map<String, Set<String>> membership, List<Diagnostic> errors) {
        List<String> parents = sig.parents();
        if (parents.isEmpty()) return;
        for (int a = 0; a < sig.atoms().size(); a++) {
            String atom = sig.atoms().get(a);
            if (parents.stream().noneMatch(parent -> contains(membership, parent, atom))) {
                report(errors, path + "/atoms/" + a,
                        "Membership must be contained in the union of parents");
            }
        }
    }

    private static String signaturePath(String base, State state, int i) {
        return i < state.types().size() ? base + "/types/" + i
                : base + "/sets/" + (i - state.types().size());
    }

    private static void visit(String name, Map<String, Signature> signatures,
            Set<String> visited, Set<String> visiting, String base, List<Diagnostic> errors) {
        if (visiting.contains(name)) {
            report(errors, base, "Signature hierarchy must be acyclic");
            return;
        }
        if (visited.contains(name) || !signatures.containsKey(name)) return;
        visiting.add(name);
        for (String parent : signatures.get(name).parents()) {
            visit(parent, signatures, visited, visiting, base, errors);
        }
        visiting.remove(name);
        visited.add(name);
    }

    private static void validateRelations(List<? extends Relation> relations, String base,
            Map<String, Signature> signatures, Map<String, Set<String>> membership,
            Map<String, Set<String>> domain, List<Diagnostic> errors) {
        Set<List<String>> seen = new HashSet<>();
        for (int r = 0; r < relations.size(); r++) {
            Relation relation = relations.get(r);
            String path = base + "/" + r;
            if (relation instanceof Field field && !seen.add(List.of(field.owner(), field.name()))) {
                report(errors, path, "Declaration must be unique within its namespace");
            }
            if (relation instanceof Field field && !signatures.containsKey(field.owner())) {
                report(errors, path + "/owner", "Field owner must be a signature in this state");
            }
            int arity = relation.types().get(0).size();
            for (int a = 0; a < relation.types().size(); a++) {
                List<String> alternative = relation.types().get(a);
                if (alternative.size() != arity) {
                    report(errors, path + "/types/" + a, "Typing alternatives must have equal arity");
                }
                for (int c = 0; c < alternative.size(); c++) {
                    if (!signatures.containsKey(alternative.get(c))) {
                        report(errors, path + "/types/" + a + "/" + c,
                                "Column signature must exist in this state");
                    }
                }
            }
            for (int t = 0; t < relation.atoms().size(); t++) {
                List<String> tuple = relation.atoms().get(t);
                String tuplePath = path + "/atoms/" + t;
                if (tuple.size() != arity) {
                    report(errors, tuplePath, "Tuple length must match typing alternatives");
                } else if (relation.types().stream().noneMatch(alt -> matches(alt, tuple, arity, domain))) {
                    report(errors, tuplePath, "Tuple must match one complete typing alternative");
                }
                if (relation instanceof Field field && (tuple.isEmpty()
                        || !contains(membership, field.owner(), tuple.get(0)))) {
                    report(errors, tuplePath, "First field column must belong to its declaring signature");
                }
            }
        }
    }

    private static boolean matches(List<String> alternative, List<String> tuple, int arity,
            Map<String, Set<String>> domain) {
        if (alternative.size() != arity) return false;
        for (int c = 0; c < arity; c++) {
            if (!contains(domain, alternative.get(c), tuple.get(c))) return false;
        }
        return true;
    }

    private static boolean contains(Map<String, Set<String>> domain, String name, String atom) {
        Set<String> members = domain.get(name);
        return members != null && members.contains(atom);
    }

    private static void report(List<Diagnostic> errors, String path, String message) {
        errors.add(new Diagnostic("semantic", path, message));
    }
}
