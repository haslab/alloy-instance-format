package pt.uminho.haslab.alloy.instance;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class JsonFixtureTest {
    private static final Path ROOT = Path.of(System.getProperty("format.projectDir"));
    private static final ObjectMapper JSON = new ObjectMapper();
    private final FormatValidator validator = new FormatValidator();

    private JsonNode read(String file) throws Exception {
        return JSON.readTree(ROOT.resolve(file).toFile());
    }

    @Test void conformanceFixturesAndInventory() throws Exception {
        JsonNode manifest = read("fixtures/manifest.json");
        for (JsonNode entry : manifest.path("valid")) {
            JsonNode document = read("fixtures/" + entry.asText());
            JsonNode before = document.deepCopy();
            assertEquals(List.of(), validator.validate(document), entry.asText());
            assertEquals(before, document, "Validation must not modify input");
        }
        for (JsonNode entry : manifest.path("invalid")) {
            var diagnostics = validator.validate(read("fixtures/" + entry.path("file").asText()));
            assertTrue(diagnostics.stream().anyMatch(d -> d.stage().equals(entry.path("stage").asText())),
                    entry + ": " + diagnostics);
        }
        for (String kind : List.of("valid", "invalid")) {
            List<String> listed = new ArrayList<>();
            for (JsonNode entry : manifest.path(kind)) {
                listed.add(kind.equals("valid") ? entry.asText() : entry.path("file").asText());
            }
            try (var files = Files.list(ROOT.resolve("fixtures/" + kind))) {
                var present = files.filter(p -> p.toString().endsWith(".json"))
                        .map(p -> kind + "/" + p.getFileName()).sorted().toList();
                assertEquals(present, listed.stream().sorted().toList());
            }
        }
    }
}
