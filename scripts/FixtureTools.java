import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import pt.uminho.haslab.alloy.instance.Diagnostic;
import pt.uminho.haslab.alloy.instance.FormatValidator;
import pt.uminho.haslab.alloy.instance.XmlImporter;
import pt.uminho.haslab.alloy.instance.XmlExporter;

/** Explicit, local-only fixture generation and native Analyzer checks. */
public final class FixtureTools {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String GENERATOR = "scripts/GenerateXmlFixtures.java";
    private static final String CHECKER = "scripts/CheckXmlRoundtrip.java";

    private FixtureTools() {}

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /** Returns 0 on success, 1 on an operational failure, and 2 for invalid usage. */
    public static int run(String[] args, PrintStream out, PrintStream err) {
        if (args == null || args.length == 0 || args[0] == null) return usage(err);
        boolean json = args[0].equals("fixtures-json");
        boolean check = args[0].equals("check-xml-native");
        boolean xml = args[0].equals("fixtures-xml");
        if ((!json && !check && !xml)
                || (json ? args.length < 1 || args.length > 2 : args.length < 2 || args.length > 3)) {
            return usage(err);
        }
        try {
            int rootIndex = json ? 1 : 2;
            Path root = Path.of(args.length > rootIndex ? args[rootIndex] : "")
                    .toAbsolutePath().normalize();
            Manifest manifest = readManifest(root);
            if (json) {
                generateJson(root, manifest, out);
                return 0;
            }
            Path jar = Path.of(args[1]).toAbsolutePath().normalize();
            verifyJar(jar, manifest.sha256());
            if (xml) {
                List<String> nativeArgs = new ArrayList<>();
                nativeArgs.add(root.resolve("fixtures/xml").toString());
                nativeArgs.addAll(manifest.names());
                return runNative(root, jar, GENERATOR, nativeArgs, out, err);
            }
            return checkNative(root, jar, manifest, out, err);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            err.println("Fixture tools: interrupted");
            return 1;
        } catch (Exception exception) {
            err.println("Fixture tools: " + exception.getMessage());
            return 1;
        }
    }

    private static int usage(PrintStream err) {
        err.println("Usage: fixtures-json [project-directory]");
        err.println("       check-xml-native <alloy-jar> [project-directory]");
        err.println("       fixtures-xml <alloy-jar> [project-directory]");
        return 2;
    }

    private record Manifest(List<String> names, String sha256) {}

    private static Manifest readManifest(Path root) throws IOException {
        requireFile(root.resolve(GENERATOR));
        requireFile(root.resolve(CHECKER));
        Path path = root.resolve("fixtures/xml/manifest.json");
        requireFile(path);
        JsonNode manifest = JSON.readTree(path.toFile());
        if (manifest == null) throw new IOException("Empty fixture manifest: " + path);
        String digest = manifest.path("artifact").path("sha256").asText("");
        if (!digest.matches("[0-9a-fA-F]{64}")) {
            throw new IOException("Fixture manifest must pin an artifact SHA-256 digest");
        }
        JsonNode fixtures = manifest.path("fixtures");
        if (!fixtures.isArray() || fixtures.isEmpty()) {
            throw new IOException("Fixture manifest must contain a nonempty fixtures array");
        }
        List<String> names = new ArrayList<>();
        var seen = new HashSet<String>();
        for (JsonNode fixture : fixtures) {
            String name = fixture.path("name").asText("");
            if (!name.matches("[A-Za-z0-9][A-Za-z0-9_-]*") || !seen.add(name)) {
                throw new IOException("Invalid or duplicate fixture name: " + name);
            }
            names.add(name);
        }
        return new Manifest(List.copyOf(names), digest);
    }

    private static void requireFile(Path path) throws IOException {
        if (!Files.isRegularFile(path)) throw new IOException("Required file is missing: " + path);
    }

    private static void verifyJar(Path jar, String pinned) throws Exception {
        requireFile(jar);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = Files.newInputStream(jar)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        if (!HexFormat.of().formatHex(digest.digest()).equalsIgnoreCase(pinned)) {
            throw new IOException("Analyzer JAR checksum does not match the pinned fixture manifest");
        }
    }

    private static JsonNode importValidated(Path original, FormatValidator validator) throws Exception {
        JsonNode document = XmlImporter.fromXml(Files.readString(original));
        List<Diagnostic> diagnostics = validator.validate(document);
        if (!diagnostics.isEmpty()) {
            throw new IOException(original.getFileName() + ": " + JSON.writeValueAsString(diagnostics));
        }
        return document;
    }

    private static void generateJson(Path root, Manifest manifest, PrintStream out) throws Exception {
        Path fixtures = root.resolve("fixtures/xml");
        Path output = fixtures.resolve("json");
        Files.createDirectories(output);
        FormatValidator validator = new FormatValidator();
        for (String name : manifest.names()) {
            JsonNode document = importValidated(fixtures.resolve(name + ".xml"), validator);
            // Overwriting is intentional only in this explicitly requested generator.
            Files.writeString(output.resolve(name + ".json"),
                    JSON.writerWithDefaultPrettyPrinter().writeValueAsString(document) + "\n");
            out.println(name + ": generated validated JSON");
        }
    }

    private static int checkNative(Path root, Path jar, Manifest manifest,
                                   PrintStream out, PrintStream err) throws Exception {
        Path temporary = Files.createTempDirectory("alloy-xml-roundtrip-");
        try {
            List<String> pairs = new ArrayList<>();
            FormatValidator validator = new FormatValidator();
            for (String name : manifest.names()) {
                Path original = root.resolve("fixtures/xml/" + name + ".xml");
                JsonNode document = importValidated(original, validator);
                Path exported = temporary.resolve(name + ".xml");
                Files.writeString(exported, XmlExporter.toXml(document));
                pairs.add(original.toString());
                pairs.add(exported.toString());
            }
            return runNative(root, jar, CHECKER, pairs, out, err);
        } finally {
            deleteTemporary(temporary);
        }
    }

    private static int runNative(Path root, Path jar, String source, List<String> args,
                                 PrintStream out, PrintStream err) throws Exception {
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Dorg.slf4j.simpleLogger.defaultLogLevel=warn", "-cp", jar.toString(), source));
        command.addAll(args);
        Path logs = Files.createTempDirectory("alloy-fixture-process-");
        Process process = null;
        try {
            Path stdout = logs.resolve("stdout");
            Path stderr = logs.resolve("stderr");
            process = new ProcessBuilder(command).directory(root.toFile())
                    .redirectOutput(stdout.toFile()).redirectError(stderr.toFile()).start();
            process.getOutputStream().close();
            int status = process.waitFor();
            try (InputStream input = Files.newInputStream(stdout)) { input.transferTo(out); }
            try (InputStream input = Files.newInputStream(stderr)) { input.transferTo(err); }
            if (status != 0) {
                err.println("Native fixture command failed with exit status " + status);
                return 1;
            }
            return 0;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
                process.waitFor();
            }
            deleteTemporary(logs);
        }
    }

    private static void deleteTemporary(Path directory) throws IOException {
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }
}
