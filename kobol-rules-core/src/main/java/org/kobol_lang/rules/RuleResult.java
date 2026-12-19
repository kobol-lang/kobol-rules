package org.kobol_lang.rules;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Immutable outcome of one rule evaluation.
 *
 * <p>Warnings and traces are normalized before construction: warnings sort by
 * code, rule name, then message; traces sort by rule name, then matched facts.
 * The output map keeps insertion order but is rendered in key order by
 * {@link #explain()}. The same policy version and facts therefore produce the
 * same printed explanation.
 */
public final class RuleResult {
    private final PolicyVersion policyVersion;
    private final Facts output;
    private final List<RuleWarning> warnings;
    private final List<RuleTrace> trace;

    private RuleResult(Builder builder) {
        this.policyVersion = builder.policyVersion;
        this.output = builder.output;
        this.warnings = normalizedWarnings(builder.warnings);
        this.trace = normalizedTrace(builder.trace);
    }

    public static Builder builder(PolicyVersion policyVersion) {
        return new Builder(policyVersion);
    }

    public PolicyVersion getPolicyVersion() {
        return policyVersion;
    }

    public Facts getOutput() {
        return output;
    }

    public List<RuleWarning> getWarnings() {
        return warnings;
    }

    public List<RuleTrace> getTrace() {
        return trace;
    }

    /** True when at least one rule fired. */
    public boolean isMatched() {
        return !trace.isEmpty();
    }

    /** Stable, human-readable decision explanation. */
    public String explain() {
        StringBuilder text = new StringBuilder();
        text.append("policy=").append(policyVersion)
            .append(" matched=").append(isMatched())
            .append(" warnings=").append(warnings.size())
            .append(" traces=").append(trace.size());

        for (RuleTrace entry : trace) {
            text.append('\n')
                .append("trace=").append(entry.getRuleName())
                .append(" facts=").append(entry.getMatchedFacts());
        }

        for (RuleWarning warning : warnings) {
            String rule = warning.getRuleName() == null ? "-" : warning.getRuleName();
            text.append('\n')
                .append("warning=").append(warning.getCode())
                .append(" rule=").append(rule)
                .append(" message=").append(warning.getMessage());
        }

        TreeMap<String, Object> sorted = new TreeMap<String, Object>(output.asMap());
        for (Map.Entry<String, Object> entry : sorted.entrySet()) {
            text.append('\n')
                .append("output=").append(entry.getKey())
                .append("=").append(String.valueOf(entry.getValue()));
        }

        return text.toString();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RuleResult)) {
            return false;
        }
        RuleResult that = (RuleResult) other;
        return policyVersion.equals(that.policyVersion) &&
            output.equals(that.output) &&
            warnings.equals(that.warnings) &&
            trace.equals(that.trace);
    }

    @Override
    public int hashCode() {
        int result = policyVersion.hashCode();
        result = 31 * result + output.hashCode();
        result = 31 * result + warnings.hashCode();
        return 31 * result + trace.hashCode();
    }

    @Override
    public String toString() {
        return explain();
    }

    private static List<RuleWarning> normalizedWarnings(Collection<RuleWarning> values) {
        List<RuleWarning> copy = new ArrayList<RuleWarning>(values);
        Collections.sort(copy, new Comparator<RuleWarning>() {
            @Override
            public int compare(RuleWarning left, RuleWarning right) {
                int result = left.getCode().compareTo(right.getCode());
                if (result != 0) {
                    return result;
                }
                result = nullableText(left.getRuleName(), right.getRuleName());
                if (result != 0) {
                    return result;
                }
                return left.getMessage().compareTo(right.getMessage());
            }
        });
        return Collections.unmodifiableList(copy);
    }

    private static List<RuleTrace> normalizedTrace(Collection<RuleTrace> values) {
        List<RuleTrace> copy = new ArrayList<RuleTrace>(values);
        Collections.sort(copy, new Comparator<RuleTrace>() {
            @Override
            public int compare(RuleTrace left, RuleTrace right) {
                int result = left.getRuleName().compareTo(right.getRuleName());
                if (result != 0) {
                    return result;
                }
                return left.getMatchedFacts().toString()
                    .compareTo(right.getMatchedFacts().toString());
            }
        });
        return Collections.unmodifiableList(copy);
    }

    private static int nullableText(String left, String right) {
        if (left == null) {
            return right == null ? 0 : -1;
        }
        return right == null ? 1 : left.compareTo(right);
    }

    /** Fluent builder. */
    public static final class Builder {
        private final PolicyVersion policyVersion;
        private Facts output = Facts.empty();
        private final List<RuleWarning> warnings = new ArrayList<RuleWarning>();
        private final List<RuleTrace> trace = new ArrayList<RuleTrace>();

        private Builder(PolicyVersion policyVersion) {
            this.policyVersion = Rules.nonNull(policyVersion, "Policy version");
        }

        public Builder output(Facts value) {
            this.output = Rules.nonNull(value, "Output");
            return this;
        }

        public Builder output(Map<String, ?> value) {
            this.output = Facts.of(value);
            return this;
        }

        public Builder warn(RuleWarning value) {
            warnings.add(Rules.nonNull(value, "Warning"));
            return this;
        }

        public Builder warnings(Collection<RuleWarning> values) {
            Rules.nonNull(values, "Warnings");
            for (RuleWarning value : values) {
                warn(value);
            }
            return this;
        }

        public Builder trace(RuleTrace value) {
            trace.add(Rules.nonNull(value, "Trace entry"));
            return this;
        }

        public Builder trace(Collection<RuleTrace> values) {
            Rules.nonNull(values, "Trace");
            for (RuleTrace value : values) {
                trace.add(Rules.nonNull(value, "Trace entry"));
            }
            return this;
        }

        public RuleResult build() {
            return new RuleResult(this);
        }
    }
}
