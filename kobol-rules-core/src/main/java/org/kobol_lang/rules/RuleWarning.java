package org.kobol_lang.rules;

/** One non-fatal policy warning, attributable to a rule when known. */
public final class RuleWarning {
    private final String ruleName;
    private final String code;
    private final String message;

    private RuleWarning(String ruleName, String code, String message) {
        this.ruleName = Rules.optionalText(ruleName, "Rule name");
        this.code = Rules.text(code, "Warning code");
        this.message = Rules.text(message, "Warning message");
    }

    public static RuleWarning of(String code, String message) {
        return new RuleWarning(null, code, message);
    }

    public static RuleWarning of(String ruleName, String code, String message) {
        return new RuleWarning(ruleName, code, message);
    }

    /** Rule name, or {@code null} when the warning is not rule-attributed. */
    public String getRuleName() {
        return ruleName;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RuleWarning)) {
            return false;
        }
        RuleWarning that = (RuleWarning) other;
        return code.equals(that.code) &&
            message.equals(that.message) &&
            (ruleName == null ? that.ruleName == null : ruleName.equals(that.ruleName));
    }

    @Override
    public int hashCode() {
        int result = code.hashCode();
        result = 31 * result + message.hashCode();
        return 31 * result + (ruleName == null ? 0 : ruleName.hashCode());
    }

    @Override
    public String toString() {
        return "RuleWarning{ruleName=" + ruleName + ", code=" + code + ", message=" + message + '}';
    }
}
