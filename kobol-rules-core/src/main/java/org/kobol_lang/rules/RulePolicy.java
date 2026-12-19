package org.kobol_lang.rules;

/**
 * One compiled, immutable rule policy.
 *
 * <p>Implementations must be safe for concurrent {@link #evaluate(RuleRequest)}
 * calls. The version identifies the exact policy revision that produced a
 * result.
 */
public interface RulePolicy extends RuleRuntime {
    PolicyVersion version();

    @Override
    RuleResult evaluate(RuleRequest request);
}
