package pt.uminho.haslab.alloy.instance.xml;

import com.ctc.wstx.api.WstxOutputProperties;
import com.ctc.wstx.stax.WstxInputFactory;
import com.ctc.wstx.stax.WstxOutputFactory;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.StdScalarSerializer;
import com.fasterxml.jackson.dataformat.xml.XmlFactory;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import com.fasterxml.jackson.dataformat.xml.deser.FromXmlParser;
import java.io.IOException;
import java.util.regex.Pattern;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;

/** XML syntax and binding only; Alloy interpretation belongs to the translator. */
public final class AlloyXmlCodec {
    private static final Pattern DECLARATION = Pattern.compile("<!DOCTYPE|<!ENTITY", Pattern.CASE_INSENSITIVE);
    private static final XmlMapper XML = createMapper();

    private AlloyXmlCodec() {}

    private static XmlMapper createMapper() {
        var input = new WstxInputFactory();
        input.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        input.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        input.setXMLResolver((publicId, systemId, baseUri, namespace) -> {
            throw new XMLStreamException("External XML resources are not supported");
        });
        var output = new WstxOutputFactory();
        output.setProperty(WstxOutputProperties.P_OUTPUT_VALIDATE_CONTENT, true);
        output.setProperty(WstxOutputProperties.P_OUTPUT_ESCAPE_CR, true);
        var factory = XmlFactory.builder().xmlInputFactory(input).xmlOutputFactory(output).build();
        var strings = new SimpleModule().addSerializer(String.class, new XmlStringSerializer());
        return XmlMapper.builder(factory)
                .addModule(strings)
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(FromXmlParser.Feature.EMPTY_ELEMENT_AS_NULL)
                .disable(FromXmlParser.Feature.PROCESS_XSI_NIL)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .defaultPropertyInclusion(JsonInclude.Value.construct(
                        JsonInclude.Include.NON_NULL, JsonInclude.Include.NON_NULL))
                .build();
    }

    public static AlloyXml read(String xml) {
        if (xml == null) throw new IllegalArgumentException("XML input must be a string");
        if (DECLARATION.matcher(xml).find()) {
            throw new IllegalArgumentException("DTD and entity declarations are not supported");
        }
        try {
            return XML.readValue(xml, AlloyXml.class);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Invalid XML: " + exception.getMessage(), exception);
        }
    }

    public static String write(AlloyXml document) {
        try {
            return XML.writerWithDefaultPrettyPrinter().writeValueAsString(document) + "\n";
        } catch (IOException exception) {
            throw new IllegalArgumentException("Cannot write XML 1.0: " + exception.getMessage(), exception);
        }
    }

    /** The writer does not reject every noncharacter/surrogate; validate, but never escape, strings here. */
    private static final class XmlStringSerializer extends StdScalarSerializer<String> {
        private XmlStringSerializer() { super(String.class); }

        @Override public void serialize(String value, JsonGenerator generator, SerializerProvider provider)
                throws IOException {
            if (!value.codePoints().allMatch(XmlStringSerializer::isXmlCharacter)) {
                throw new IOException("Value contains a character not representable in XML 1.0");
            }
            generator.writeString(value);
        }

        private static boolean isXmlCharacter(int codePoint) {
            return codePoint == 0x9 || codePoint == 0xA || codePoint == 0xD
                    || (codePoint >= 0x20 && codePoint <= 0xD7FF)
                    || (codePoint >= 0xE000 && codePoint <= 0xFFFD)
                    || (codePoint >= 0x10000 && codePoint <= 0x10FFFF);
        }
    }
}
