package org.kobol_lang.rules;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Holds the active policy and swaps it atomically after a successful reload.
 *
 * <p>{@link #evaluate(RuleRequest)} reads the active policy once, so a reload
 * never mixes two policy versions inside one evaluation. A failed reload leaves
 * the previous policy active and surfaces the failure to the caller.
 */
public final class RulePolicyRegistry implements RuleRuntime {
    private final RulePolicyLoader loader;
    private final AtomicReference<RulePolicy> active = new AtomicReference<RulePolicy>();

    public RulePolicyRegistry(RulePolicyLoader loader) {
        this.loader = Rules.nonNull(loader, "Policy loader");
    }

    /** Loads and installs a new policy. Returns the new version. */
    public synchronized PolicyVersion reload() {
        RulePolicy next;
        try {
            next = loader.load();
        } catch (RuleException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw RuleException.of(
                RuleCodes.RELOAD_FAILED,
                RuleErrorCategory.TERMINAL,
                "Policy reload failed; the previous policy stays active.",
                failure
            );
        }

        if (next == null) {
            throw RuleException.of(
                RuleCodes.POLICY_MISSING,
                RuleErrorCategory.CONFIGURATION,
                "Policy loader returned no policy."
            );
        }

        active.set(next);
        return next.version();
    }

    /** Evaluates with the active policy, or fails closed when none is loaded. */
    @Override
    public RuleResult evaluate(RuleRequest request) {
        RulePolicy policy = active.get();
        if (policy == null) {
            throw RuleException.of(
                RuleCodes.POLICY_MISSING,
                RuleErrorCategory.CONFIGURATION,
                "No rule policy is loaded."
            );
        }
        return policy.evaluate(request);
    }

    /** Active version, or {@code null} before the first successful reload. */
    public PolicyVersion getVersion() {
        RulePolicy policy = active.get();
        return policy == null ? null : policy.version();
    }

    public boolean isLoaded() {
        return active.get() != null;
    }
}
