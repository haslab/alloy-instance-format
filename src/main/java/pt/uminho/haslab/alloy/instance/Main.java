package pt.uminho.haslab.alloy.instance;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/** Command-line access to validation and translation; never overwrites an output file. */
public final class Main {
    private static final ObjectMapper JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private Main() {}

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /** Returns 0 on success, 1 on invalid content or an operational error, 2 on usage errors. */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length < 2 || args.length > 3
                || !List.of("validate", "xml-to-json", "json-to-xml").contains(args[0])
                || (args[0].equals("validate") && args.length != 2)) {
            err.println("Usage: validate <input.json>");
            err.println("       xml-to-json <input.xml> [new-output.json]");
            err.println("       json-to-xml <input.json> [new-output.xml]");
            return 2;
        }
        try {
            String input = Files.readString(Path.of(args[1]), StandardCharsets.UTF_8);
            JsonNode document = args[0].equals("xml-to-json")
                    ? XmlImporter.fromXml(input) : JSON.readTree(input);
            List<Diagnostic> diagnostics = new FormatValidator().validate(document);
            if (!diagnostics.isEmpty()) {
                for (Diagnostic diagnostic : diagnostics) {
                    err.printf("%s %s: %s%n", diagnostic.stage(), diagnostic.path(), diagnostic.message());
                }
                return 1;
            }
            if (args[0].equals("validate")) {
                out.println("Valid instance document");
                return 0;
            }
            String result = args[0].equals("xml-to-json")
                    ? JSON.writerWithDefaultPrettyPrinter().writeValueAsString(document)
                    : XmlExporter.toXml(document);
            if (!result.endsWith("\n")) result += "\n";
            if (args.length == 3) {
                Files.writeString(Path.of(args[2]), result, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            } else {
                out.print(result);
            }
            return 0;
        } catch (IOException | IllegalArgumentException exception) {
            err.println("Error: " + exception.getMessage());
            return 1;
        }
    }
}
