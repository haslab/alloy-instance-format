package pt.uminho.haslab.alloy.instance.xml;

import com.fasterxml.jackson.annotation.JsonMerge;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import java.util.ArrayList;
import java.util.List;

/** Native Analyzer XML structure, separate from the shared JSON instance model. */
@JacksonXmlRootElement(localName = "alloy")
public final class AlloyXml {
    @JacksonXmlProperty(isAttribute = true)
    public String builddate;

    @JsonMerge
    @JacksonXmlElementWrapper(useWrapping = false)
    @JacksonXmlProperty(localName = "instance")
    public List<Instance> instances = new ArrayList<>();

    @JsonMerge
    @JacksonXmlElementWrapper(useWrapping = false)
    @JacksonXmlProperty(localName = "source")
    public List<Source> sources = new ArrayList<>();

    public static final class Instance {
        @JacksonXmlProperty(isAttribute = true) public int bitwidth;
        @JacksonXmlProperty(isAttribute = true) public long maxseq;
        @JacksonXmlProperty(isAttribute = true) public long mintrace;
        @JacksonXmlProperty(isAttribute = true) public long maxtrace;
        @JacksonXmlProperty(isAttribute = true) public String command;
        @JacksonXmlProperty(isAttribute = true) public String filename;
        @JacksonXmlProperty(isAttribute = true) public long tracelength;
        @JacksonXmlProperty(isAttribute = true) public long looplength;
        @JacksonXmlProperty(isAttribute = true) public String metamodel;

        @JsonMerge
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "sig")
        public List<Sig> sigs = new ArrayList<>();

        @JsonMerge
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "field")
        public List<Relation> fields = new ArrayList<>();

        @JsonMerge
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "skolem")
        public List<Relation> skolems = new ArrayList<>();
    }

    /** Nullable strings preserve the distinction between absent and explicit "no" flags. */
    public static class Flags {
        @JacksonXmlProperty(isAttribute = true) public String builtin;
        @JacksonXmlProperty(isAttribute = true, localName = "abstract") public String isAbstract;
        @JacksonXmlProperty(isAttribute = true) public String one;
        @JacksonXmlProperty(isAttribute = true) public String lone;
        @JacksonXmlProperty(isAttribute = true) public String some;
        @JacksonXmlProperty(isAttribute = true, localName = "private") public String isPrivate;
        @JacksonXmlProperty(isAttribute = true) public String meta;
        @JacksonXmlProperty(isAttribute = true) public String exact;
        @JacksonXmlProperty(isAttribute = true, localName = "enum") public String isEnum;
        @JacksonXmlProperty(isAttribute = true, localName = "var") public String isVar;
    }

    public static final class Sig extends Flags {
        @JacksonXmlProperty(isAttribute = true, localName = "ID") public String id;
        @JacksonXmlProperty(isAttribute = true) public String label;
        @JacksonXmlProperty(isAttribute = true, localName = "parentID") public String parentId;

        @JsonMerge
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "atom")
        public List<Atom> atoms = new ArrayList<>();

        @JsonMerge
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "type")
        public List<TypeRef> parents = new ArrayList<>();
    }

    public static final class Relation extends Flags {
        @JacksonXmlProperty(isAttribute = true, localName = "ID") public String id;
        @JacksonXmlProperty(isAttribute = true) public String label;
        @JacksonXmlProperty(isAttribute = true, localName = "parentID") public String parentId;

        @JsonMerge
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "tuple")
        public List<Tuple> tuples = new ArrayList<>();

        @JsonMerge
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "types")
        public List<Types> types = new ArrayList<>();
    }

    public static final class Atom {
        @JacksonXmlProperty(isAttribute = true) public String label;

        public Atom() {}
        public Atom(String label) { this.label = label; }
    }

    public static final class TypeRef {
        @JacksonXmlProperty(isAttribute = true, localName = "ID") public String id;

        public TypeRef() {}
        public TypeRef(String id) { this.id = id; }
    }

    public static final class Tuple {
        @JsonMerge
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "atom")
        public List<Atom> atoms = new ArrayList<>();
    }

    public static final class Types {
        @JsonMerge
        @JacksonXmlElementWrapper(useWrapping = false)
        @JacksonXmlProperty(localName = "type")
        public List<TypeRef> types = new ArrayList<>();
    }

    public static final class Source {
        @JacksonXmlProperty(isAttribute = true) public String filename;
        @JacksonXmlProperty(isAttribute = true) public String content;
    }
}
