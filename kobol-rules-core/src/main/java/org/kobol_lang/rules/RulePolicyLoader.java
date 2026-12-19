package org.kobol_lang.rules;

/**
 * Compiles or loads a rule policy.
 *
 * <p>A loader either returns a fully compiled policy or throws a typed
 * {@link RuleException}. It must not return {@code null}.
 */
@FunctionalInterface
public interface RulePolicyLoader {
    RulePolicy load();
}
