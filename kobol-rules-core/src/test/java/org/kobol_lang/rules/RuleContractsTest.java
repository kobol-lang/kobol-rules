package org.kobol_lang.rules;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuleContractsTest {
    private static final PolicyVersion VERSION = PolicyVersion.of("eligibility", "1.0.0");

    @Test
    void policyVersionRequiresNameAndVersion() {
        assertThrows(IllegalArgumentException.class, () -> PolicyVersion.of("", "1.0.0"));
        assertThrows(IllegalArgumentException.class, () -> PolicyVersion.of("eligibility", " "));
        assertEquals("eligibility@1.0.0", VERSION.toString());
        assertEquals(VERSION, PolicyVersion.of("eligibility", "1.0.0"));
        assertNotEquals(VERSION, PolicyVersion.of("eligibility", "2.0.0"));
    }

    @Test
    void factsAreFrozenAndOrdered() {
        Facts facts = Facts.builder()
            .put("customer", "c-1")
            .put("amount", 250L)
            .build();

        assertEquals(2, facts.size());
        assertEquals("c-1", facts.get("customer"));
        assertTrue(facts.contains("amount"));
        assertThrows(UnsupportedOperationException.class, () -> facts.asMap().put("x", "y"));
        assertThrows(IllegalArgumentException.class, () -> facts.get(" "));
        assertTrue(Facts.empty().isEmpty());
    }

    @Test
    void factsRejectNullValuesAndNames() {
        assertThrows(NullPointerException.class, () -> Facts.builder().put("x", null));
        assertThrows(IllegalArgumentException.class, () -> Facts.builder().put("", "value"));
        assertThrows(NullPointerException.class,
            () -> Facts.of(Collections.singletonMap("x", null)));
    }

    @Test
    void requestCarriesOptionalCorrelationId() {
        Facts facts = Facts.builder().put("amount", 10L).build();
        RuleRequest anonymous = RuleRequest.of(facts);
        RuleRequest correlated = RuleRequest.of("corr-1", facts);

        assertNull(anonymous.getCorrelationId());
        assertEquals("corr-1", correlated.getCorrelationId());
        assertThrows(IllegalArgumentException.class, () -> RuleRequest.of(" ", facts));
        assertSame(facts, correlated.getFacts());
    }

    @Test
    void contextSnapshotsOutputAndWarnings() {
        RuleContext context = new RuleContext();
        context.emit("tier", "GOLD");
        context.warn("review", "Review needed");
        context.warn("gold-rule", "RATE_LIMIT", "Soft limit reached");

        Map<String, Object> output = context.getOutput();
        assertEquals("GOLD", output.get("tier"));
        assertThrows(UnsupportedOperationException.class, () -> output.put("x", "y"));
        assertEquals(2, context.getWarnings().size());
        assertEquals("gold-rule", context.getWarnings().get(1).getRuleName());
        assertThrows(UnsupportedOperationException.class,
            () -> context.getWarnings().clear());
    }

    @Test
    void resultNormalizesWarningsAndTrace() {
        Map<String, Object> output = new LinkedHashMap<String, Object>();
        output.put("z", 1);
        output.put("a", 2);

        RuleResult result = RuleResult.builder(VERSION)
            .output(output)
            .warn(RuleWarning.of("B_CODE", "second"))
            .warn(RuleWarning.of("alpha-rule", "A_CODE", "first"))
            .trace(RuleTrace.of("z-rule", java.util.Arrays.asList("order", "customer")))
            .trace(RuleTrace.of("a-rule", Collections.singletonList("customer")))
            .build();

        assertTrue(result.isMatched());
        assertEquals("A_CODE", result.getWarnings().get(0).getCode());
        assertEquals("a-rule", result.getTrace().get(0).getRuleName());
        assertEquals(
            java.util.Arrays.asList("customer", "order"),
            result.getTrace().get(1).getMatchedFacts()
        );
        assertTrue(result.explain().contains("trace=a-rule facts=[customer]"));
        assertTrue(result.explain().contains("output=a=2"));
    }

    @Test
    void resultWithNoTraceIsUnmatched() {
        RuleResult result = RuleResult.builder(VERSION).build();
        assertFalse(result.isMatched());
        assertTrue(result.getWarnings().isEmpty());
        assertTrue(result.explain().startsWith("policy=eligibility@1.0.0 matched=false"));
    }

    @Test
    void diagnosticAndExceptionExposeNamedCode() {
        RuleDiagnostic diagnostic = RuleDiagnostic.of(
            RuleCodes.POLICY_INVALID,
            RuleErrorCategory.CONFIGURATION,
            "Policy does not compile",
            "Fix the DRL"
        );
        RuleException failure = new RuleException(diagnostic);

        assertEquals(RuleCodes.POLICY_INVALID, failure.getCode());
        assertEquals(RuleErrorCategory.CONFIGURATION, failure.getCategory());
        assertEquals("Policy does not compile", failure.getMessage());
        assertTrue(failure.getDiagnostic().toString().contains("Fix: Fix the DRL"));
    }

    @Test
    void registryFailsClosedBeforeFirstLoad() {
        RulePolicyRegistry registry = new RulePolicyRegistry(() -> policy(VERSION));

        assertFalse(registry.isLoaded());
        assertNull(registry.getVersion());

        RuleException failure = assertThrows(
            RuleException.class,
            () -> registry.evaluate(RuleRequest.of(Facts.empty()))
        );
        assertEquals(RuleCodes.POLICY_MISSING, failure.getCode());
        assertEquals(RuleErrorCategory.CONFIGURATION, failure.getCategory());
    }

    @Test
    void registrySwapsPolicyAtomically() {
        PolicyVersion next = PolicyVersion.of("eligibility", "2.0.0");
        AtomicInteger loads = new AtomicInteger();
        RulePolicyRegistry registry = new RulePolicyRegistry(() ->
            loads.incrementAndGet() == 1 ? policy(VERSION) : policy(next)
        );

        assertEquals(VERSION, registry.reload());
        assertEquals("1.0.0", registry.evaluate(request()).getPolicyVersion().getVersion());

        assertEquals(next, registry.reload());
        assertEquals("2.0.0", registry.getVersion().getVersion());
        assertEquals("2.0.0", registry.evaluate(request()).getPolicyVersion().getVersion());
    }

    @Test
    void runtimeAcceptsExpectedVersionAndRejectsMismatch() {
        RuleRuntime runtime = policy(VERSION);

        assertEquals(
            VERSION,
            runtime.evaluate(VERSION, request()).getPolicyVersion()
        );

        RuleException failure = assertThrows(
            RuleException.class,
            () -> runtime.evaluate(
                PolicyVersion.of("eligibility", "2.0.0"),
                request()
            )
        );
        assertEquals(RuleCodes.POLICY_VERSION_MISMATCH, failure.getCode());
        assertEquals(RuleErrorCategory.CONFIGURATION, failure.getCategory());
    }

    @Test
    void registryImplementsRuleRuntimeVersionCheck() {
        RulePolicyRegistry registry = new RulePolicyRegistry(() -> policy(VERSION));
        registry.reload();

        RuleRuntime runtime = registry;
        assertEquals(
            VERSION,
            runtime.evaluate(VERSION, request()).getPolicyVersion()
        );
    }

    @Test
    void runtimeRejectsNullResult() {
        RuleRuntime runtime = request -> null;

        RuleException failure = assertThrows(
            RuleException.class,
            () -> runtime.evaluate(VERSION, request())
        );
        assertEquals(RuleCodes.RULE_EXECUTION_FAILED, failure.getCode());
        assertEquals(RuleErrorCategory.TERMINAL, failure.getCategory());
    }

    @Test
    void failedReloadKeepsPreviousPolicyActive() {
        PolicyVersion next = PolicyVersion.of("eligibility", "2.0.0");
        AtomicInteger loads = new AtomicInteger();
        RulePolicyRegistry registry = new RulePolicyRegistry(() -> {
            if (loads.incrementAndGet() == 1) {
                return policy(VERSION);
            }
            throw RuleException.of(
                RuleCodes.POLICY_INVALID,
                RuleErrorCategory.CONFIGURATION,
                "Broken policy"
            );
        });

        registry.reload();
        RuleException failure = assertThrows(RuleException.class, registry::reload);

        assertEquals(RuleCodes.POLICY_INVALID, failure.getCode());
        assertEquals(VERSION, registry.getVersion());
        assertEquals("1.0.0", registry.evaluate(request()).getPolicyVersion().getVersion());
    }

    @Test
    void reloadWrapsUnknownLoaderFailuresAndRejectsNull() {
        RulePolicyRegistry broken = new RulePolicyRegistry(() -> {
            throw new IllegalStateException("boom");
        });
        RuleException wrapped = assertThrows(RuleException.class, broken::reload);
        assertEquals(RuleCodes.RELOAD_FAILED, wrapped.getCode());
        assertTrue(broken.isLoaded() == false);

        RulePolicyRegistry empty = new RulePolicyRegistry(() -> null);
        RuleException missing = assertThrows(RuleException.class, empty::reload);
        assertEquals(RuleCodes.POLICY_MISSING, missing.getCode());
    }

    private static RuleRequest request() {
        return RuleRequest.of(Facts.builder().put("amount", 10L).build());
    }

    private static RulePolicy policy(PolicyVersion version) {
        return new RulePolicy() {
            @Override
            public PolicyVersion version() {
                return version;
            }

            @Override
            public RuleResult evaluate(RuleRequest request) {
                return RuleResult.builder(version)
                    .output(Collections.<String, Object>singletonMap("ok", true))
                    .build();
            }
        };
    }
}
