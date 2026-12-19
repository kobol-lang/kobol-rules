package org.kobol_lang.rules;

/** Typed, fail-closed rule failure. */
public class RuleException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final RuleDiagnostic diagnostic;

    public RuleException(RuleDiagnostic diagnostic) {
        super(Rules.nonNull(diagnostic, "Diagnostic").getMessage());
        this.diagnostic = diagnostic;
    }

    public RuleException(RuleDiagnostic diagnostic, Throwable cause) {
        super(Rules.nonNull(diagnostic, "Diagnostic").getMessage(), cause);
        this.diagnostic = diagnostic;
    }

    public static RuleException of(
        String code,
        RuleErrorCategory category,
        String message
    ) {
        return new RuleException(RuleDiagnostic.of(code, category, message));
    }

    public static RuleException of(
        String code,
        RuleErrorCategory category,
        String message,
        Throwable cause
    ) {
        return new RuleException(RuleDiagnostic.of(code, category, message), cause);
    }

    public RuleDiagnostic getDiagnostic() {
        return diagnostic;
    }

    public String getCode() {
        return diagnostic.getCode();
    }

    public RuleErrorCategory getCategory() {
        return diagnostic.getCategory();
    }
}
