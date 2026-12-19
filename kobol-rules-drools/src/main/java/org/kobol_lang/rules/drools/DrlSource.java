package org.kobol_lang.rules.drools;

/**
 * One DRL resource handed to the policy compiler.
 *
 * <p>The name becomes the resource path inside the in-memory KIE file system.
 * It must end in {@code .drl} and must not escape the resource root.
 */
public final class DrlSource {
    private final String name;
    private final String content;

    private DrlSource(String name, String content) {
        this.name = validatedName(name);
        this.content = validatedContent(content);
    }

    public static DrlSource of(String name, String content) {
        return new DrlSource(name, content);
    }

    public String getName() {
        return name;
    }

    public String getContent() {
        return content;
    }

    private static String validatedName(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("DRL source name is required");
        }
        if (!value.endsWith(".drl")) {
            throw new IllegalArgumentException("DRL source name must end in .drl: " + value);
        }
        if (value.startsWith("/") || value.startsWith("\\") || value.contains("..")) {
            throw new IllegalArgumentException("DRL source name must be a relative path: " + value);
        }
        return value;
    }

    private static String validatedContent(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("DRL source content is required");
        }
        return value;
    }
}
