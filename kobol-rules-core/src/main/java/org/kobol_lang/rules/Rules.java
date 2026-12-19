package org.kobol_lang.rules;

import java.util.Objects;

/** Validation helpers for immutable rule records. */
final class Rules {
    private Rules() {
    }

    static String text(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(name + " is required");
        }
        return value;
    }

    static String optionalText(String value, String name) {
        if (value == null) {
            return null;
        }
        if (value.trim().isEmpty()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }

    static <T> T nonNull(T value, String name) {
        return Objects.requireNonNull(value, name + " is required");
    }
}
