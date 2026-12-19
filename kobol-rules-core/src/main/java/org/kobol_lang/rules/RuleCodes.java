package org.kobol_lang.rules;

/** Stable diagnostic codes emitted by rule contracts and adapters. */
public final class RuleCodes {
    /** No policy is loaded. */
    public static final String POLICY_MISSING = "POLICY_MISSING";
    /** Policy source is malformed or does not compile. */
    public static final String POLICY_INVALID = "POLICY_INVALID";
    /** Policy source attempts a forbidden database, network, or broker call. */
    public static final String POLICY_IO_DENIED = "POLICY_IO_DENIED";
    /** A loaded policy failed while evaluating facts. */
    public static final String RULE_EXECUTION_FAILED = "RULE_EXECUTION_FAILED";
    /** A request is missing or malformed. */
    public static final String REQUEST_INVALID = "REQUEST_INVALID";
    /** A reload failed and the previous policy stays active. */
    public static final String RELOAD_FAILED = "RELOAD_FAILED";
    /** A runtime evaluated a different policy version than the caller requested. */
    public static final String POLICY_VERSION_MISMATCH = "POLICY_VERSION_MISMATCH";

    private RuleCodes() {
    }
}
