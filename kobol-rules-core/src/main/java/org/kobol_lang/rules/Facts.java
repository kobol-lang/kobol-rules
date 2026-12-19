package org.kobol_lang.rules;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable, ordered assembly of external rule facts.
 *
 * <p>Facts are named so traces and diagnostics can refer to them without
 * leaking a vendor type. The map is frozen at construction. The values are
 * caller-owned; a rule policy must treat them as read-only and must not retain
 * them after {@link RulePolicy#evaluate(RuleRequest)} returns.
 */
public final class Facts {
    private final Map<String, Object> values;

    private Facts(Builder builder) {
        this.values = Collections.unmodifiableMap(
            new LinkedHashMap<String, Object>(builder.values)
        );
    }

    public static Facts empty() {
        return new Builder().build();
    }

    public static Facts of(Map<String, ?> values) {
        return builder().putAll(values).build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public Object get(String name) {
        return values.get(Rules.text(name, "Fact name"));
    }

    public boolean contains(String name) {
        return values.containsKey(Rules.text(name, "Fact name"));
    }

    public int size() {
        return values.size();
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    /** Frozen fact map in insertion order. */
    public Map<String, Object> asMap() {
        return values;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Facts)) {
            return false;
        }
        Facts that = (Facts) other;
        return values.equals(that.values);
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }

    @Override
    public String toString() {
        return values.toString();
    }

    /** Fluent builder that rejects blank names and null values. */
    public static final class Builder {
        private final Map<String, Object> values = new LinkedHashMap<String, Object>();

        private Builder() {
        }

        public Builder put(String name, Object value) {
            values.put(
                Rules.text(name, "Fact name"),
                Rules.nonNull(value, "Fact value")
            );
            return this;
        }

        public Builder putAll(Map<String, ?> source) {
            Rules.nonNull(source, "Fact map");
            for (Map.Entry<String, ?> entry : source.entrySet()) {
                put(entry.getKey(), entry.getValue());
            }
            return this;
        }

        public Facts build() {
            return new Facts(this);
        }
    }
}
