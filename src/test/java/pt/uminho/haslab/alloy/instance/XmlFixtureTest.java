package pt.uminho.haslab.alloy.instance;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

/** Checks the native fixture corpus independently of translator golden files. */
class XmlFixtureTest {
    private final Path root = Path.of(System.getProperty("format.projectDir", "."), "fixtures", "xml");
    private final ObjectMapper mapper = new ObjectMapper();

    private static List<Element> elements(Node node, String tag) {
        var matches = node instanceof Element element ? element.getElementsByTagName(tag)
            : ((org.w3c.dom.Document) node).getElementsByTagName(tag);
        List<Element> result = new ArrayList<>();
        for (int i = 0; i < matches.getLength(); i++) result.add((Element) matches.item(i));
        return result;
    }

    private static Element label(List<Element> nodes, String name) {
        return nodes.stream().filter(node -> node.getAttribute("label").equals(name)
            || node.getAttribute("label").equals("this/" + name)).findFirst()
            .orElseThrow(() -> new AssertionError("Missing label " + name));
    }

    private static List<String> atomLabels(Element node) {
        return elements(node, "atom").stream().map(atom -> atom.getAttribute("label")).sorted().toList();
    }

    private static List<String> tupleText(Element node) {
        return elements(node, "tuple").stream().map(tuple -> String.join(" -> ",
            elements(tuple, "atom").stream().map(atom -> atom.getAttribute("label")).toList())).sorted().toList();
    }

    private static List<String> typeNames(Element state, Element node) {
        List<Element> signatures = elements(state, "sig");
        return elements(node, "type").stream().map(type -> signatures.stream()
            .filter(sig -> sig.getAttribute("ID").equals(type.getAttribute("ID"))).findFirst()
            .orElseThrow(() -> new AssertionError("Unknown signature ID " + type.getAttribute("ID")))
            .getAttribute("label")).toList();
    }

    private static List<List<String>> alternatives(Element state, Element relation) {
        return elements(relation, "types").stream().map(types -> typeNames(state, types))
            .sorted(Comparator.comparing(Object::toString)).toList();
    }

    private static org.w3c.dom.Document parse(String source) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        var builder = factory.newDocumentBuilder();
        builder.setEntityResolver((publicId, systemId) -> { throw new IllegalArgumentException("External entities disabled"); });
        builder.setErrorHandler(new DefaultHandler() {
            @Override public void warning(SAXParseException exception) throws SAXParseException { throw exception; }
            @Override public void error(SAXParseException exception) throws SAXParseException { throw exception; }
            @Override public void fatalError(SAXParseException exception) throws SAXParseException { throw exception; }
        });
        return builder.parse(new InputSource(new StringReader(source)));
    }

    @TestFactory Stream<DynamicTest> nativeFixtureFeatures() throws Exception {
        JsonNode manifest = mapper.readTree(root.resolve("manifest.json").toFile());
        List<DynamicTest> tests = new ArrayList<>();
        for (JsonNode fixture : manifest.path("fixtures")) {
            String name = fixture.path("name").asText();
            tests.add(DynamicTest.dynamicTest("native XML " + name + ": references, typing, source, trace and advertised features", () -> {
                String source = Files.readString(root.resolve(name + ".xml"));
                var document = parse(source);
                assertEquals("alloy", document.getDocumentElement().getTagName());
                assertFalse(source.contains("/Users/") || source.contains("/home/"), "Fixtures must not expose local absolute paths");
                List<Element> states = elements(document, "instance");
                assertFalse(states.isEmpty());
                assertTrue(Integer.parseInt(states.get(0).getAttribute("tracelength")) <= states.size());
                for (Element state : states) {
                    assertEquals("models/" + name + ".als", state.getAttribute("filename"));
                    String loopEncoding = manifest.path("loopEncoding").asText();
                    assertTrue(state.hasAttribute(loopEncoding));
                    int loopLength = Integer.parseInt(state.getAttribute(loopEncoding));
                    assertTrue(loopLength > 0 && loopLength <= states.size());
                    if (Integer.parseInt(state.getAttribute("maxtrace")) < 0) assertEquals(1, states.size());
                    List<Element> sigs = elements(state, "sig");
                    Set<String> sigIds = new HashSet<>();
                    for (Element sig : sigs) sigIds.add(sig.getAttribute("ID"));
                    List<Element> relations = new ArrayList<>(elements(state, "field"));
                    relations.addAll(elements(state, "skolem"));
                    List<Element> records = new ArrayList<>(sigs);
                    records.addAll(relations);
                    Set<String> recordIds = new HashSet<>();
                    for (Element record : records) recordIds.add(record.getAttribute("ID"));
                    assertEquals(records.size(), recordIds.size());
                    for (Element record : records) if (record.hasAttribute("parentID")) assertTrue(sigIds.contains(record.getAttribute("parentID")));
                    for (Element type : elements(state, "type")) assertTrue(sigIds.contains(type.getAttribute("ID")));
                    for (Element relation : relations) {
                        List<Element> alternatives = elements(relation, "types");
                        assertFalse(alternatives.isEmpty(), "Empty relations and skolems still need typing");
                        Set<Integer> arities = new HashSet<>();
                        for (Element types : alternatives) arities.add(elements(types, "type").size());
                        assertEquals(1, arities.size());
                        int arity = arities.iterator().next();
                        for (Element tuple : elements(relation, "tuple")) assertEquals(arity, elements(tuple, "atom").size());
                    }
                }
                List<Element> embedded = elements(document, "source");
                assertEquals(1, embedded.size());
                assertEquals("models/" + name + ".als", embedded.get(0).getAttribute("filename"));
                assertEquals(Files.readString(root.resolve("models").resolve(name + ".als")), embedded.get(0).getAttribute("content"));
                featureChecks(name, states);
            }));
        }
        return tests.stream();
    }

    private static void featureChecks(String name, List<Element> states) {
        Element state = states.get(0);
        List<Element> sigs = elements(state, "sig"), fields = elements(state, "field");
        switch (name) {
            case "enumerations" -> {
                Element color = label(sigs, "Color");
                assertEquals("yes", color.getAttribute("enum"));
                assertEquals("yes", color.getAttribute("abstract"));
                for (String memberName : List.of("Red", "Green", "Blue")) {
                    Element member = label(sigs, memberName);
                    assertEquals(color.getAttribute("ID"), member.getAttribute("parentID"));
                    assertEquals("yes", member.getAttribute("one"));
                    assertEquals(1, atomLabels(member).size());
                }
                assertEquals(List.of("this/Item", "this/Color"), typeNames(state, label(fields, "color")));
            }
            case "hierarchy-exact-union" -> {
                Element subset = label(sigs, "X");
                assertEquals("yes", subset.getAttribute("exact"));
                assertEquals(List.of("this/A", "this/B"), typeNames(state, subset).stream().sorted().toList());
                List<String> union = new ArrayList<>(atomLabels(label(sigs, "A")));
                union.addAll(atomLabels(label(sigs, "B")));
                assertEquals(union.stream().sorted().toList(), atomLabels(subset));
            }
            case "builtin-int", "builtin-string" -> {
                String builtin = name.equals("builtin-int") ? "Int" : "String";
                Element subset = label(sigs, "X");
                assertEquals(List.of(builtin), typeNames(state, subset));
                assertFalse(atomLabels(subset).isEmpty());
                if (builtin.equals("String")) assertTrue(atomLabels(subset).contains("\"hello\""));
                assertFalse(subset.hasAttribute("parentID"));
                assertEquals("yes", label(sigs, builtin).getAttribute("builtin"));
                assertFalse(elements(label(fields, "r"), "tuple").isEmpty());
                assertFalse(elements(label(fields, "s"), "tuple").isEmpty());
            }
            case "fields-union" -> {
                for (String fieldName : List.of("r", "s")) {
                    Element field = label(fields, fieldName);
                    List<List<String>> expected = fieldName.equals("r")
                        ? List.of(List.of("this/A", "this/A"), List.of("this/A", "this/B"),
                            List.of("this/B", "this/A"), List.of("this/B", "this/B"))
                        : List.of(List.of("this/A", "this/C", "this/A"), List.of("this/A", "this/C", "this/B"),
                            List.of("this/B", "this/C", "this/A"), List.of("this/B", "this/C", "this/B"));
                    assertEquals(expected, alternatives(state, field));
                    assertEquals(label(sigs, "X").getAttribute("ID"), field.getAttribute("parentID"));
                    assertFalse(elements(field, "tuple").isEmpty());
                }
                assertTrue(alternatives(state, label(fields, "t")).size() > 1);
                assertTrue(alternatives(state, label(fields, "t")).stream().allMatch(types -> types.size() == 3));
            }
            case "hierarchy-subsets" -> {
                Element parent = label(sigs, "A");
                assertEquals("yes", parent.getAttribute("abstract"));
                for (String child : List.of("B", "C")) assertEquals(parent.getAttribute("ID"), label(sigs, child).getAttribute("parentID"));
                Element selected = label(sigs, "D");
                assertEquals(2, elements(selected, "type").size());
                assertEquals(List.of("this/B", "this/C"), typeNames(state, selected).stream().sorted().toList());
                for (String child : List.of("B", "C")) assertTrue(atomLabels(selected).stream().anyMatch(atomLabels(label(sigs, child))::contains));
                assertFalse(selected.hasAttribute("exact"));
            }
            case "fields-higher-arity" -> {
                for (String field : List.of("r", "s", "t")) {
                    assertEquals(3 + List.of("r", "s", "t").indexOf(field), typeNames(state, label(fields, field)).size());
                    assertFalse(elements(label(fields, field), "tuple").isEmpty());
                }
            }
            case "fields-overloaded" -> {
                List<Element> overloaded = fields.stream().filter(field -> field.getAttribute("label").equals("r")).toList();
                assertEquals(2, overloaded.size());
                assertEquals(2, overloaded.stream().map(field -> field.getAttribute("parentID")).distinct().count());
            }
            case "skolems-some", "skolems-some-var" -> {
                List<Element> witnesses = elements(state, "skolem").stream()
                    .filter(skolem -> !skolem.getAttribute("label").startsWith("$this/")).toList();
                assertFalse(witnesses.isEmpty());
                assertTrue(witnesses.stream().anyMatch(skolem -> !elements(skolem, "tuple").isEmpty()));
                if (name.equals("skolems-some-var")) {
                    assertEquals("yes", label(sigs, "Y").getAttribute("var"));
                    assertTrue(states.stream().anyMatch(s -> !atomLabels(label(elements(s, "sig"), "Y")).equals(atomLabels(label(sigs, "Y")))));
                }
            }
            case "skolems-funs", "skolems-funs-var" -> {
                List<Element> functions = elements(state, "skolem");
                if (name.equals("skolems-funs")) {
                    assertEquals(List.of("univ"), typeNames(state, label(functions, "$this/f")));
                    assertEquals(List.of("this/C"), typeNames(state, label(functions, "$this/g")));
                    List<Element> h = functions.stream().filter(f -> f.getAttribute("label").equals("$this/h")).toList();
                    assertEquals(2, h.size());
                    assertEquals(Set.of(2, 3), h.stream().map(f -> typeNames(state, f).size()).collect(java.util.stream.Collectors.toSet()));
                } else {
                    List<List<String>> values = states.stream().map(s -> tupleText(label(elements(s, "skolem"), "$this/x"))).toList();
                    assertTrue(values.stream().distinct().count() > 1);
                    assertEquals("yes", label(fields, "r").getAttribute("var"));
                }
            }
            case "builtin-seq" -> {
                assertEquals("yes", label(sigs, "Int").getAttribute("builtin"));
                assertEquals("yes", label(sigs, "seq/Int").getAttribute("builtin"));
                assertTrue(Integer.parseInt(state.getAttribute("maxseq")) > 0);
                assertEquals(List.of("this/Y", "seq/Int", "this/X"), typeNames(state, label(fields, "r")));
                assertEquals(List.of("this/Y", "seq/Int", "this/X", "this/Y"), typeNames(state, label(fields, "s")));
            }
            case "var-top-level", "var-subset" -> {
                assertTrue(states.size() >= 3);
                for (String mutable : name.equals("var-top-level") ? List.of("A", "B") : List.of("A")) {
                    List<Element> nodes = states.stream().map(s -> label(elements(s, "sig"), mutable)).toList();
                    assertTrue(nodes.stream().allMatch(node -> node.getAttribute("var").equals("yes")));
                    assertTrue(nodes.stream().map(XmlFixtureTest::atomLabels).distinct().count() >= 3);
                }
                assertTrue(states.stream().flatMap(s -> elements(s, "field").stream()).allMatch(field -> field.getAttribute("var").equals("yes")));
                if (name.equals("var-subset")) assertEquals(List.of("this/X", "this/Y"), typeNames(state, label(sigs, "A")));
            }
            case "skolems-funs-past" -> {
                assertEquals(4, states.size());
                assertEquals(2, Integer.parseInt(state.getAttribute("tracelength")));
                assertEquals(2, Integer.parseInt(state.getAttribute("looplength")));
                List<Element> seen = states.stream().map(s -> label(elements(s, "skolem"), "$this/x")).toList();
                assertEquals(states.size(), seen.size());
                assertNotEquals(tupleText(seen.get(0)), tupleText(seen.get(2)));
            }
            default -> fail("Missing feature checks for " + name);
        }
    }

    @Test void manifestInventoriesEveryGeneratedFileAndModel() throws Exception {
        JsonNode manifest = mapper.readTree(root.resolve("manifest.json").toFile());
        List<String> expected = new ArrayList<>();
        for (JsonNode fixture : manifest.path("fixtures")) expected.add(fixture.path("name").asText());
        expected.sort(Comparator.naturalOrder());
        assertEquals(16, expected.size());
        assertEquals(expected, inventory(root, ".xml"));
        assertEquals(expected, inventory(root.resolve("models"), ".als"));
        assertTrue(manifest.path("artifact").path("sha256").asText().matches("[0-9a-f]{64}"));
        assertEquals("6.2.0", manifest.path("analyzerVersion").asText());
    }

    private static List<String> inventory(Path directory, String extension) throws Exception {
        try (var paths = Files.list(directory)) {
            return paths.map(path -> path.getFileName().toString()).filter(name -> name.endsWith(extension))
                .map(name -> name.substring(0, name.length() - extension.length())).sorted().toList();
        }
    }
}
