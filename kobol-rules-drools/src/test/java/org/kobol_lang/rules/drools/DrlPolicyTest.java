package org.kobol_lang.rules.drools;

import org.kobol_lang.rules.Facts;
import org.kobol_lang.rules.PolicyVersion;
import org.kobol_lang.rules.RuleCodes;
import org.kobol_lang.rules.RuleErrorCategory;
import org.kobol_lang.rules.RuleException;
import org.kobol_lang.rules.RulePolicy;
import org.kobol_lang.rules.RulePolicyRegistry;
import org.kobol_lang.rules.RuleRequest;
import org.kobol_lang.rules.RuleResult;
import org.kobol_lang.rules.RuleTrace;
import org.kobol_lang.rules.RuleWarning;
import org.kobol_lang.rules.drools.fixture.Customer;
import org.kobol_lang.rules.drools.fixture.Order;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DrlPolicyTest {
    private static final PolicyVersion ELIGIBILITY = PolicyVersion.of("eligibility", "1.0.0");
    private static final PolicyVersion PRICING = PolicyVersion.of("pricing", "1.0.0");

    @Test
    void loadsAndEvaluatesEligibilityPolicy() {
        RulePolicy policy = eligibility();

        RuleResult result = policy.evaluate(request(
            "verified-gold",
            new Customer("c-1", "GOLD", 30, true),
            new Order("o-1", 250L, "USD")
        ));

        assertEquals(ELIGIBILITY, result.getPolicyVersion());
        assertEquals(0.10, result.getOutput().get("discount"));
        assertTrue(result.isMatched());
        assertTrue(result.getWarnings().isEmpty());
        assertEquals(1, result.getTrace().size());
        RuleTrace trace = result.getTrace().get(0);
        assertEquals("gold-discount", trace.getRuleName());
        assertEquals(
            java.util.Arrays.asList("customer", "order"),
            trace.getMatchedFacts()
        );
    }

    @Test
    void emitsAttributedWarningsForUnverifiedCustomer() {
        RuleResult result = eligibility().evaluate(request(
            "unverified",
            new Customer("c-2", "SILVER", 17, false),
            new Order("o-2", 10L, "USD")
        ));

        assertFalse(result.getOutput().contains("discount"));
        assertEquals(2, result.getWarnings().size());
        assertEquals(
            java.util.Arrays.asList("AGE_REVIEW", "VERIFY_CUSTOMER"),
            java.util.Arrays.asList(
                result.getWarnings().get(0).getCode(),
                result.getWarnings().get(1).getCode()
            )
        );
        RuleWarning age = result.getWarnings().get(0);
        assertEquals("age-review", age.getRuleName());
        assertTrue(age.getMessage().contains("under 18"));
    }

    @Test
    void evaluationIsDeterministicForSameFactsAndVersion() {
        RulePolicy policy = eligibility();
        RuleRequest request = request(
            "repeat",
            new Customer("c-3", "GOLD", 40, false),
            new Order("o-3", 500L, "EUR")
        );

        RuleResult first = policy.evaluate(request);
        RuleResult second = policy.evaluate(request);

        assertEquals(first, second);
        assertEquals(first.explain(), second.explain());
        assertEquals(1, first.getTrace().size());
    }

    @Test
    void concurrentEvaluationsDoNotShareState() throws Exception {
        RulePolicy policy = eligibility();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<RuleResult>> tasks = new ArrayList<Callable<RuleResult>>();
            for (int i = 0; i < 64; i++) {
                final int index = i;
                tasks.add(() -> policy.evaluate(request(
                    "concurrent-" + index,
                    new Customer("c-" + index, "GOLD", 30, true),
                    new Order("o-" + index, 250L, "USD")
                )));
            }

            List<Future<RuleResult>> futures = pool.invokeAll(tasks, 60, TimeUnit.SECONDS);
            for (Future<RuleResult> future : futures) {
                RuleResult result = future.get(5, TimeUnit.SECONDS);
                assertEquals(0.10, result.getOutput().get("discount"));
                assertEquals(1, result.getTrace().size());
                assertTrue(result.getWarnings().isEmpty());
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void secondWorkloadUsesDifferentPolicy() {
        DrlPolicyLoader loader = new DrlPolicyLoader(
            PRICING,
            Collections.singletonList(PolicyFixtures.source("pricing.drl"))
        );
        RulePolicy policy = loader.load();

        RuleResult gold = policy.evaluate(request(
            "pricing-gold",
            new Customer("c-4", "GOLD", 30, true),
            new Order("o-4", 75L, "USD")
        ));
        RuleResult standard = policy.evaluate(request(
            "pricing-standard",
            new Customer("c-5", "SILVER", 30, true),
            new Order("o-5", 75L, "USD")
        ));

        assertEquals(42L, gold.getOutput().get("price"));
        assertEquals(60L, standard.getOutput().get("price"));
        assertEquals("gold-price", gold.getTrace().get(0).getRuleName());
        assertEquals("standard-price", standard.getTrace().get(0).getRuleName());
    }

    @Test
    void emptyPolicyFailsClosed() {
        RuleException failure = assertThrows(
            RuleException.class,
            () -> new DrlPolicyLoader(ELIGIBILITY, Collections.<DrlSource>emptyList()).load()
        );

        assertEquals(RuleCodes.POLICY_MISSING, failure.getCode());
        assertEquals(RuleErrorCategory.CONFIGURATION, failure.getCategory());
    }

    @Test
    void missingContextGlobalFailsClosed() {
        DrlSource source = DrlSource.of(
            "no-context.drl",
            "package demo\n" +
                "rule \"noop\"\n" +
                "when\n" +
                "    eval(true)\n" +
                "then\n" +
                "end\n"
        );
        RuleException failure = assertThrows(
            RuleException.class,
            () -> new DrlPolicyLoader(ELIGIBILITY, Collections.singletonList(source)).load()
        );

        assertEquals(RuleCodes.POLICY_INVALID, failure.getCode());
        assertTrue(failure.getMessage().contains("kobolContext"));
    }

    @Test
    void invalidDrlFailsClosedWithPolicyDiagnostic() {
        DrlSource source = DrlSource.of(
            "broken.drl",
            "package demo\n" +
                "global org.kobol_lang.rules.RuleContext kobolContext\n" +
                "rule \"broken\"\n" +
                "when\n" +
                "    this is not a pattern\n" +
                "then\n" +
                "end\n"
        );
        RuleException failure = assertThrows(
            RuleException.class,
            () -> new DrlPolicyLoader(ELIGIBILITY, Collections.singletonList(source)).load()
        );

        assertEquals(RuleCodes.POLICY_INVALID, failure.getCode());
        assertEquals(RuleErrorCategory.CONFIGURATION, failure.getCategory());
    }

    @Test
    void forbiddenDatabaseImportIsRejected() {
        DrlSource source = DrlSource.of(
            "jdbc.drl",
            "package demo\n" +
                "import java.sql.Connection\n" +
                "global org.kobol_lang.rules.RuleContext kobolContext\n" +
                "rule \"noop\"\n" +
                "when\n" +
                "    eval(true)\n" +
                "then\n" +
                "end\n"
        );
        RuleException failure = assertThrows(
            RuleException.class,
            () -> new DrlPolicyLoader(ELIGIBILITY, Collections.singletonList(source)).load()
        );

        assertEquals(RuleCodes.POLICY_IO_DENIED, failure.getCode());
        assertTrue(failure.getMessage().contains("java.sql."));
    }

    @Test
    void forbiddenServiceGlobalIsRejected() {
        DrlSource source = DrlSource.of(
            "global.drl",
            "package demo\n" +
                "global javax.sql.DataSource dataSource\n" +
                "global org.kobol_lang.rules.RuleContext kobolContext\n" +
                "rule \"noop\"\n" +
                "when\n" +
                "    eval(true)\n" +
                "then\n" +
                "end\n"
        );
        RuleException failure = assertThrows(
            RuleException.class,
            () -> new DrlPolicyLoader(ELIGIBILITY, Collections.singletonList(source)).load()
        );

        assertEquals(RuleCodes.POLICY_IO_DENIED, failure.getCode());
        assertTrue(failure.getMessage().contains("javax.sql.DataSource"));
    }

    @Test
    void forbiddenNetworkTokenInsideRuleBodyIsRejected() {
        DrlSource source = DrlSource.of(
            "network.drl",
            "package demo\n" +
                "global org.kobol_lang.rules.RuleContext kobolContext\n" +
                "rule \"fetch\"\n" +
                "when\n" +
                "    eval(true)\n" +
                "then\n" +
                "    new java.net.URL(\"http://example.invalid\");\n" +
                "end\n"
        );
        RuleException failure = assertThrows(
            RuleException.class,
            () -> new DrlPolicyLoader(ELIGIBILITY, Collections.singletonList(source)).load()
        );

        assertEquals(RuleCodes.POLICY_IO_DENIED, failure.getCode());
    }

    @Test
    void classLoaderEscapeIsRejected() {
        DrlSource source = DrlSource.of(
            "classloader.drl",
            "package demo\n" +
                "global org.kobol_lang.rules.RuleContext kobolContext\n" +
                "rule \"escape\"\n" +
                "when\n" +
                "    eval(true)\n" +
                "then\n" +
                "    getClass().getClassLoader();\n" +
                "end\n"
        );
        RuleException failure = assertThrows(
            RuleException.class,
            () -> new DrlPolicyLoader(ELIGIBILITY, Collections.singletonList(source)).load()
        );

        assertEquals(RuleCodes.POLICY_IO_DENIED, failure.getCode());
    }

    @Test
    void commentsDoNotTriggerTheIoGuard() {
        DrlSource source = DrlSource.of(
            "commented.drl",
            "package demo\n" +
                "// import java.sql.Connection is deliberately not used\n" +
                "import org.kobol_lang.rules.drools.fixture.Customer\n" +
                "global org.kobol_lang.rules.RuleContext kobolContext\n" +
                "rule \"noop\"\n" +
                "when\n" +
                "    Customer(tier == \"PLATINUM\")\n" +
                "then\n" +
                "end\n"
        );
        RulePolicy policy = new DrlPolicyLoader(ELIGIBILITY, Collections.singletonList(source)).load();
        assertNotNull(policy);
        assertFalse(policy.evaluate(request("comment", new Customer("c-6", "GOLD", 30, true)))
            .isMatched());
    }

    @Test
    void sourceNameMustBeRelativeDrl() {
        assertThrows(IllegalArgumentException.class, () -> DrlSource.of("policy.txt", "x"));
        assertThrows(IllegalArgumentException.class, () -> DrlSource.of("/policy.drl", "x"));
        assertThrows(IllegalArgumentException.class, () -> DrlSource.of("../policy.drl", "x"));
        assertThrows(IllegalArgumentException.class, () -> DrlSource.of("policy.drl", " "));
    }

    @Test
    void registryReloadSwapsVersionAtomically() {
        List<RulePolicyLoaderChoice> choices = new ArrayList<RulePolicyLoaderChoice>();
        choices.add(new RulePolicyLoaderChoice(ELIGIBILITY, "eligibility.drl"));
        choices.add(new RulePolicyLoaderChoice(PRICING, "pricing.drl"));

        final int[] index = {0};
        RulePolicyRegistry registry = new RulePolicyRegistry(() -> {
            RulePolicyLoaderChoice choice = choices.get(index[0]);
            return new DrlPolicyLoader(
                choice.version,
                Collections.singletonList(PolicyFixtures.source(choice.fixture))
            ).load();
        });

        assertEquals(ELIGIBILITY, registry.reload());
        RuleResult before = registry.evaluate(request(
            "before",
            new Customer("c-7", "GOLD", 30, true),
            new Order("o-7", 250L, "USD")
        ));
        assertEquals(0.10, before.getOutput().get("discount"));
        assertEquals(ELIGIBILITY, before.getPolicyVersion());

        index[0] = 1;
        assertEquals(PRICING, registry.reload());
        RuleResult after = registry.evaluate(request(
            "after",
            new Customer("c-8", "GOLD", 30, true),
            new Order("o-8", 75L, "USD")
        ));
        assertEquals(42L, after.getOutput().get("price"));
        assertEquals(PRICING, after.getPolicyVersion());
        assertFalse(after.getOutput().contains("discount"));
        assertEquals(PRICING, registry.getVersion());
    }

    @Test
    void failedReloadKeepsPreviousCompiledPolicy() {
        final boolean[] fail = {false};
        RulePolicyRegistry registry = new RulePolicyRegistry(() -> {
            if (fail[0]) {
                return new DrlPolicyLoader(
                    PRICING,
                    Collections.singletonList(DrlSource.of(
                        "broken.drl",
                        "package demo\n" +
                            "global org.kobol_lang.rules.RuleContext kobolContext\n" +
                            "rule \"broken\"\n" +
                            "when\n" +
                            "    not a pattern\n" +
                            "then\n" +
                            "end\n"
                    ))
                ).load();
            }
            return eligibility();
        });

        assertEquals(ELIGIBILITY, registry.reload());
        fail[0] = true;

        RuleException failure = assertThrows(RuleException.class, registry::reload);
        assertEquals(RuleCodes.POLICY_INVALID, failure.getCode());
        assertEquals(ELIGIBILITY, registry.getVersion());

        RuleResult stillActive = registry.evaluate(request(
            "still-active",
            new Customer("c-9", "GOLD", 30, true),
            new Order("o-9", 250L, "USD")
        ));
        assertEquals(ELIGIBILITY, stillActive.getPolicyVersion());
        assertEquals(0.10, stillActive.getOutput().get("discount"));
    }

    private static final class RulePolicyLoaderChoice {
        private final PolicyVersion version;
        private final String fixture;

        private RulePolicyLoaderChoice(PolicyVersion version, String fixture) {
            this.version = version;
            this.fixture = fixture;
        }
    }

    private static RulePolicy eligibility() {
        return new DrlPolicyLoader(
            ELIGIBILITY,
            Collections.singletonList(PolicyFixtures.source("eligibility.drl"))
        ).load();
    }

    private static RuleRequest request(String correlationId, Object... facts) {
        Facts.Builder builder = Facts.builder();
        for (Object fact : facts) {
            if (fact instanceof Customer) {
                builder.put("customer", fact);
            } else if (fact instanceof Order) {
                builder.put("order", fact);
            } else {
                throw new IllegalArgumentException("Unknown fact: " + fact);
            }
        }
        return RuleRequest.of(correlationId, builder.build());
    }
}
