import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import edu.mit.csail.sdg.alloy4.XMLNode;
import edu.mit.csail.sdg.ast.Sig;
import edu.mit.csail.sdg.ast.Type;
import edu.mit.csail.sdg.translator.A4Solution;
import edu.mit.csail.sdg.translator.A4SolutionReader;
import edu.mit.csail.sdg.translator.A4Tuple;
import edu.mit.csail.sdg.translator.A4TupleSet;

/** Check the actual native reader, not just our XML parser. No solving needed. */
public class CheckXmlRoundtrip {
    public static void main(String[] args) throws Exception {
        if (args.length == 0 || args.length % 2 != 0) throw new IllegalArgumentException("Expected original/exported XML pairs");
        for (int index = 0; index < args.length; index += 2) {
            A4Solution original = A4SolutionReader.read(null, new XMLNode(new File(args[index])));
            A4Solution restored = A4SolutionReader.read(null, new XMLNode(new File(args[index + 1])));
            if (original.getTraceLength() != restored.getTraceLength()
                || original.getLoopState() != restored.getLoopState()) {
                throw new IllegalStateException(args[index] + ": native trace/loop changed");
            }
            if (!declarations(original).equals(declarations(restored))
                || !skolemDeclarations(original).equals(skolemDeclarations(restored))) {
                throw new IllegalStateException(args[index] + ": native declaration typing, flags or hierarchy changed");
            }
            for (int state = 0; state < original.getTraceLength(); state++) {
                if (!snapshot(original, state).equals(snapshot(restored, state))
                    || !skolemSnapshot(original, state).equals(skolemSnapshot(restored, state))) {
                    throw new IllegalStateException(args[index] + ": native content changed at state " + state);
                }
            }
            System.out.println(new File(args[index]).getName() + ": native reader confirms signature, field and skolem tuples and accessible declaration typing, flags and hierarchy; trace/loop unchanged");
        }
    }

    // Keep components separate: labels can contain punctuation used by a string key.
    private record Identity(String kind, String owner, String label, int arity) {}

    private record Declaration(Set<List<String>> types, Set<String> flags, Set<String> parents) {}

    private record SkolemDeclaration(String name, Set<List<String>> types) {}

    private record SkolemValue(String name, Set<List<String>> types, Set<String> tuples) {}

    private static Identity signatureIdentity(Sig sig) {
        return new Identity("sig", "", sig.label, sig.type().arity());
    }

    private static Identity fieldIdentity(Sig.Field field) {
        return new Identity("field", field.sig.label, field.label, field.type().arity());
    }

    private static <T> void putUnique(Map<Identity, T> map, Identity identity, T value) {
        // Reject every collision remaining in the AST, even for identical values.
        // XML entries already renamed or collapsed by the reader are not visible here.
        if (map.putIfAbsent(identity, value) != null) {
            throw new IllegalStateException("Duplicate native declaration identity: " + identity);
        }
    }

    private static Map<Identity, Declaration> declarations(A4Solution solution) {
        var result = new HashMap<Identity, Declaration>();
        for (Sig sig : solution.getAllReachableSigs()) {
            var flags = new TreeSet<String>();
            if (sig.builtin) flags.add("builtin");
            if (sig.isAbstract != null) flags.add("abstract");
            if (sig.isLone != null) flags.add("lone");
            if (sig.isOne != null) flags.add("one");
            if (sig.isSome != null) flags.add("some");
            if (sig.isPrivate != null) flags.add("private");
            if (sig.isMeta != null) flags.add("meta");
            if (sig.isEnum != null) flags.add("enum");
            if (sig.isVariable != null) flags.add("var");
            var parents = new TreeSet<String>();
            if (sig instanceof Sig.PrimSig primitive) {
                flags.add("primitive");
                if (primitive.parent != null) parents.add(primitive.parent.label);
            } else if (sig instanceof Sig.SubsetSig subset) {
                flags.add("subset");
                if (subset.exact) flags.add("exact");
                for (Sig parent : subset.parents) parents.add(parent.label);
            }
            putUnique(result, signatureIdentity(sig), new Declaration(types(sig.type()), flags, parents));
            for (Sig.Field field : sig.getFields()) {
                var fieldFlags = new TreeSet<String>();
                if (field.isPrivate != null) fieldFlags.add("private");
                if (field.isMeta != null) fieldFlags.add("meta");
                if (field.isVariable != null) fieldFlags.add("var");
                if (field.defined) fieldFlags.add("defined");
                putUnique(result, fieldIdentity(field),
                        new Declaration(types(field.type()), fieldFlags, Set.of()));
            }
        }
        return result;
    }

    private static Map<SkolemDeclaration, Integer> skolemDeclarations(A4Solution solution) {
        // Count full records: duplicate names and types are independent declarations.
        // ExprVar exposes a type, but the reader does not retain skolem flags.
        var result = new HashMap<SkolemDeclaration, Integer>();
        for (var skolem : solution.getAllSkolems()) {
            result.merge(new SkolemDeclaration(skolem.label, types(skolem.type())), 1, Integer::sum);
        }
        return result;
    }

    private static Set<List<String>> types(Type type) {
        // Compare resolved AST alternatives, not XML IDs/order or object identity.
        // The reader normalizes subset columns and reconstructs field owner types;
        // information lost there cannot be checked through the resulting AST.
        var result = new HashSet<List<String>>();
        for (var product : type) {
            var columns = new ArrayList<String>();
            for (int column = 0; column < product.arity(); column++) {
                columns.add(product.get(column).label);
            }
            result.add(List.copyOf(columns));
        }
        return result;
    }

    private static Map<Identity, TreeSet<String>> snapshot(A4Solution solution, int state) throws Exception {
        var result = new HashMap<Identity, TreeSet<String>>();
        for (Sig sig : solution.getAllReachableSigs()) {
            putUnique(result, signatureIdentity(sig), tuples(solution.eval(sig, state)));
            for (Sig.Field field : sig.getFields()) {
                putUnique(result, fieldIdentity(field), tuples(solution.eval(field, state)));
            }
        }
        return result;
    }

    private static Map<SkolemValue, Integer> skolemSnapshot(A4Solution solution, int state) throws Exception {
        // Include tuples in each counted record, preserving their association with typing.
        var result = new HashMap<SkolemValue, Integer>();
        for (var skolem : solution.getAllSkolems()) {
            result.merge(new SkolemValue(skolem.label, types(skolem.type()),
                    tuples((A4TupleSet) solution.eval(skolem, state))), 1, Integer::sum);
        }
        return result;
    }

    private static TreeSet<String> tuples(A4TupleSet tuples) {
        var result = new TreeSet<String>();
        for (A4Tuple tuple : tuples) result.add(tuple.toString());
        return result;
    }
}
