package pt.uminho.haslab.alloy.instance;

/** A schema or semantic validation failure at a JSON Pointer path. */
public record Diagnostic(String stage, String path, String message) {}
