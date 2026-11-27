package pt.uminho.haslab.alloy.instance;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

class XmlTranslationTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final Path fixtures = Path.of("fixtures", "xml");

    private String xml(String name) throws IOException { return Files.readString(fixtures.resolve(name + ".xml")); }
    private ObjectNode imported(String name) throws IOException { return XmlImporter.fromXml(xml(name)); }
    private void valid(JsonNode document) { assertEquals(List.of(), new FormatValidator().validate(document)); }
    private ArrayNode ordered(JsonNode values) {
        List<JsonNode> nodes = new ArrayList<>();
        values.forEach(nodes::add);
        nodes.sort(Comparator.comparing(JsonNode::toString));
        ArrayNode result = mapper.createArrayNode();
        nodes.forEach(result::add);
        return result;
    }
    // Ignore set ordering and native trace-length normalization, but preserve
    // state order, tuple column order and repeated records.
    private ObjectNode canonical(JsonNode document) {
        ObjectNode result = document.deepCopy();
        ((ObjectNode) result.path("metadata")).put("tracelength", document.path("states").size());
        for (JsonNode state : result.path("states")) {
            for (String kind : List.of("types", "sets", "rels", "skolems")) {
                ArrayNode records = mapper.createArrayNode();
                for (JsonNode value : state.path(kind)) {
                    ObjectNode record = value.deepCopy();
                    record.set("atoms", ordered(record.path("atoms")));
                    if (kind.equals("sets")) record.set("parents", ordered(record.path("parents")));
                    if (kind.equals("rels") || kind.equals("skolems")) record.set("types", ordered(record.path("types")));
                    records.add(record);
                }
                ((ObjectNode) state).set(kind, ordered(records));
            }
        }
        return result;
    }

    @TestFactory Stream<DynamicTest> nativeFixtures() throws IOException {
        JsonNode manifest = mapper.readTree(fixtures.resolve("manifest.json").toFile());
        List<DynamicTest> tests = new ArrayList<>();
        assertFalse(manifest.path("fixtures").isEmpty());
        for (JsonNode fixture : manifest.path("fixtures")) {
            String name = fixture.path("name").asText();
            tests.add(DynamicTest.dynamicTest("XML↔JSON " + name, () -> {
                ObjectNode document = imported(name);
                valid(document);
                assertEquals(mapper.readTree(fixtures.resolve("json").resolve(name + ".json").toFile()), document);
                JsonNode before = document.deepCopy();
                ObjectNode restored = XmlImporter.fromXml(XmlExporter.toXml(document));
                valid(restored);
                assertEquals(canonical(document), canonical(restored));
                assertEquals(before, document, "Export must not change input");
            }));
        }
        return tests.stream();
    }

    @Test void pairedFixturesCoverEveryNativeExample() throws IOException {
        Set<String> expected = new HashSet<>();
        for (JsonNode fixture : mapper.readTree(fixtures.resolve("manifest.json").toFile()).path("fixtures")) expected.add(fixture.path("name").asText() + ".json");
        try (var files = Files.list(fixtures.resolve("json"))) {
            assertEquals(expected, new HashSet<>(files.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(".json")).toList()));
        }
    }
}
