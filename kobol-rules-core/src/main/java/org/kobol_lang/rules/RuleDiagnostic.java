package org.kobol_lang.rules;

import java.io.Serializable;

/** Named, immutable rule failure detail. */
public final class RuleDiagnostic implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String code;
    private final RuleErrorCategory category;
    private final String message;
    private final String remediation;

    private RuleDiagnostic(
        String code,
        RuleErrorCategory category,
        String message,
        String remediation
    ) {
        this.code = Rules.text(code, "Diagnostic code");
        this.category = Rules.nonNull(category, "Diagnostic category");
        this.message = Rules.text(message, "Diagnostic message");
        this.remediation = remediation == null ? "" : remediation;
    }

    public static RuleDiagnostic of(
        String code,
        RuleErrorCategory category,
        String message
    ) {
        return new RuleDiagnostic(code, category, message, "");
    }

    public static RuleDiagnostic of(
        String code,
        RuleErrorCategory category,
        String message,
        String remediation
    ) {
        return new RuleDiagnostic(code, category, message, remediation);
    }

    public String getCode() {
        return code;
    }

    public RuleErrorCategory getCategory() {
        return category;
    }

    public String getMessage() {
        return message;
    }

    public String getRemediation() {
        return remediation;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RuleDiagnostic)) {
            return false;
        }
        RuleDiagnostic that = (RuleDiagnostic) other;
        return code.equals(that.code) &&
            category == that.category &&
            message.equals(that.message) &&
            remediation.equals(that.remediation);
    }

    @Override
    public int hashCode() {
        int result = code.hashCode();
        result = 31 * result + category.hashCode();
        result = 31 * result + message.hashCode();
        return 31 * result + remediation.hashCode();
    }

    @Override
    public String toString() {
        return code + "[" + category + "]: " + message +
            (remediation.isEmpty() ? "" : " Fix: " + remediation);
    }
}
