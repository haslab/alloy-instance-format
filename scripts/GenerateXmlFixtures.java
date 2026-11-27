import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeSet;

import edu.mit.csail.sdg.alloy4.A4Reporter;
import edu.mit.csail.sdg.alloy4.Version;
import edu.mit.csail.sdg.alloy4.XMLNode;
import edu.mit.csail.sdg.ast.Sig;
import edu.mit.csail.sdg.parser.CompUtil;
import edu.mit.csail.sdg.translator.A4Options;
import edu.mit.csail.sdg.translator.A4Solution;
import edu.mit.csail.sdg.translator.A4SolutionReader;
import edu.mit.csail.sdg.translator.A4SolutionWriter;
import edu.mit.csail.sdg.translator.A4Tuple;
import edu.mit.csail.sdg.translator.A4TupleSet;
import edu.mit.csail.sdg.translator.TranslateAlloyToKodkod;
import kodkod.engine.satlab.SATFactory;

/** Generate fixtures through the native Analyzer writer, then read them back. */
public class GenerateXmlFixtures {
    public static void main(String[] args) throws Exception {
        if (args.length < 2) throw new IllegalArgumentException("Expected XML directory and fixture names");
        Path directory = Path.of(args[0]);
        System.out.println("Using Alloy " + Version.version());
        for (int index = 1; index < args.length; index++) {
            String name = args[index];
            String filename = "models/" + name + ".als";
            String model = Files.readString(directory.resolve(filename), StandardCharsets.UTF_8);
            var world = CompUtil.parseEverything_fromString(A4Reporter.NOP, model);
            var options = new A4Options();
            options.originalFilename = filename;
            options.solver = SATFactory.get("sat4j");
            options.skolemDepth = 2;
            A4Solution solution = TranslateAlloyToKodkod.execute_command(A4Reporter.NOP,
                world.getAllReachableSigs(), world.getAllCommands().get(0), options);
            if (!solution.satisfiable()) throw new IllegalStateException(name + " is unsatisfiable");
            Path output = directory.resolve(name + ".xml");
            try (var writer = new PrintWriter(Files.newBufferedWriter(output, StandardCharsets.UTF_8))) {
                A4SolutionWriter.writeInstance(A4Reporter.NOP, solution, writer,
                    world.getAllFunc(), Map.of(filename, model));
                if (writer.checkError()) throw new IllegalStateException("Could not write " + output);
            }
            A4Solution restored = A4SolutionReader.read(world.getAllReachableSigs(), new XMLNode(output.toFile()));
            int unrolls = 0;
            for (var function : world.getAllFunc()) {
                if (function.count() == 0 && function.call().type().hasTuple()) {
                    unrolls = Math.max(unrolls, function.getBody().pastDepth());
                }
            }
            int loopLength = solution.getTraceLength() - solution.getLoopState();
            int emittedStates = solution.getTraceLength() + unrolls * loopLength;
            if (emittedStates != restored.getTraceLength()
                || emittedStates - loopLength != restored.getLoopState()) {
                throw new IllegalStateException(name + ": trace metadata changed on readback");
            }
            for (int state = 0; state < emittedStates; state++) {
                for (Sig signature : world.getAllReachableSigs()) {
                    assertTuples(solution.eval(signature, state), restored.eval(signature, state), name + ": " + signature);
                    for (Sig.Field field : signature.getFields()) {
                        assertTuples(solution.eval(field, state), restored.eval(field, state), name + ": " + field);
                    }
                }
            }
            System.out.println(name + ": wrote and read back " + emittedStates + " state(s)");
        }
    }

    private static void assertTuples(A4TupleSet original, A4TupleSet restored, String label) {
        if (!tuples(original).equals(tuples(restored))) {
            throw new IllegalStateException(label + ": tuple content changed on readback");
        }
    }

    private static TreeSet<String> tuples(A4TupleSet tuples) {
        var result = new TreeSet<String>();
        for (A4Tuple tuple : tuples) result.add(tuple.toString());
        return result;
    }
}
