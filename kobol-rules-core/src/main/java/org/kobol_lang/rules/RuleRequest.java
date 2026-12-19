package org.kobol_lang.rules;

/** Immutable input to one rule evaluation. */
public final class RuleRequest {
    private final String correlationId;
    private final Facts facts;

    private RuleRequest(String correlationId, Facts facts) {
        this.correlationId = Rules.optionalText(correlationId, "Correlation id");
        this.facts = Rules.nonNull(facts, "Facts");
    }

    public static RuleRequest of(Facts facts) {
        return new RuleRequest(null, facts);
    }

    public static RuleRequest of(String correlationId, Facts facts) {
        return new RuleRequest(correlationId, facts);
    }

    /** Correlation id, or {@code null} when the caller does not supply one. */
    public String getCorrelationId() {
        return correlationId;
    }

    public Facts getFacts() {
        return facts;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RuleRequest)) {
            return false;
        }
        RuleRequest that = (RuleRequest) other;
        return facts.equals(that.facts) &&
            (correlationId == null ? that.correlationId == null : correlationId.equals(that.correlationId));
    }

    @Override
    public int hashCode() {
        int result = facts.hashCode();
        return 31 * result + (correlationId == null ? 0 : correlationId.hashCode());
    }

    @Override
    public String toString() {
        return "RuleRequest{correlationId=" + correlationId + ", facts=" + facts + '}';
    }
}
