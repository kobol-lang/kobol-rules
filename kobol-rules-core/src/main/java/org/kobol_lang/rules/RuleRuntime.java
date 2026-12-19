package org.kobol_lang.rules;

/**
 * Vendor-neutral runtime used to evaluate one immutable rule request.
 *
 * <p>The implementation may be a compiled policy or an atomically reloadable
 * policy registry. It must reject an unexpected policy version.
 */
public interface RuleRuntime {
    RuleResult evaluate(RuleRequest request);

    default RuleResult evaluate(PolicyVersion expected, RuleRequest request) {
        Rules.nonNull(expected, "Expected policy version");
        RuleResult result = evaluate(request);
        if (result == null) {
            throw new RuleException(
                RuleDiagnostic.of(
                    RuleCodes.RULE_EXECUTION_FAILED,
                    RuleErrorCategory.TERMINAL,
                    "Rule runtime returned no result for policy " + expected + ".",
                    "Return an immutable RuleResult or throw a typed RuleException."
                )
            );
        }
        if (!expected.equals(result.getPolicyVersion())) {
            throw new RuleException(
                RuleDiagnostic.of(
                    RuleCodes.POLICY_VERSION_MISMATCH,
                    RuleErrorCategory.CONFIGURATION,
                    "Expected policy " + expected + " but runtime produced " +
                        result.getPolicyVersion() + ".",
                    "Load the expected policy version before evaluation."
                )
            );
        }
        return result;
    }
}
