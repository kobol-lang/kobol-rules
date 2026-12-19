package org.kobol_lang.rules;

/** Named category for a rule failure. */
public enum RuleErrorCategory {
    /** Configuration or policy content must change before retry. */
    CONFIGURATION,
    /** The operation cannot succeed without an external change. */
    TERMINAL,
    /** A retry after a transient condition may succeed. */
    RETRYABLE
}
