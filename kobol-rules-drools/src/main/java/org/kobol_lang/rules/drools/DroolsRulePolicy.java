package org.kobol_lang.rules.drools;

import org.kobol_lang.rules.PolicyVersion;
import org.kobol_lang.rules.RuleCodes;
import org.kobol_lang.rules.RuleContext;
import org.kobol_lang.rules.RuleErrorCategory;
import org.kobol_lang.rules.RuleException;
import org.kobol_lang.rules.RulePolicy;
import org.kobol_lang.rules.RuleRequest;
import org.kobol_lang.rules.RuleResult;
import org.kobol_lang.rules.RuleTrace;
import org.kie.api.KieBase;
import org.kie.api.event.rule.AfterMatchFiredEvent;
import org.kie.api.event.rule.DefaultAgendaEventListener;
import org.kie.api.runtime.StatelessKieSession;
import org.kie.api.runtime.rule.Match;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Compiled Drools policy. Each evaluation gets a fresh stateless session and a
 * fresh output context, so concurrent callers do not share engine state.
 */
final class DroolsRulePolicy implements RulePolicy {
    private final PolicyVersion version;
    private final KieBase kieBase;

    DroolsRulePolicy(PolicyVersion version, KieBase kieBase) {
        this.version = version;
        this.kieBase = kieBase;
    }

    @Override
    public PolicyVersion version() {
        return version;
    }

    @Override
    public RuleResult evaluate(RuleRequest request) {
        if (request == null) {
            throw RuleException.of(
                RuleCodes.REQUEST_INVALID,
                RuleErrorCategory.CONFIGURATION,
                "Rule request is required."
            );
        }

        StatelessKieSession session = kieBase.newStatelessKieSession();
        RuleContext context = new RuleContext();
        session.setGlobal(DrlPolicyLoader.CONTEXT_GLOBAL, context);

        IdentityHashMap<Object, String> factNames = new IdentityHashMap<Object, String>();
        for (Map.Entry<String, Object> entry : request.getFacts().asMap().entrySet()) {
            factNames.put(entry.getValue(), entry.getKey());
        }

        List<RuleTrace> trace = new ArrayList<RuleTrace>();
        session.addEventListener(new DefaultAgendaEventListener() {
            @Override
            public void afterMatchFired(AfterMatchFiredEvent event) {
                Match match = event.getMatch();
                List<String> matched = new ArrayList<String>();
                for (Object object : match.getObjects()) {
                    String name = factNames.get(object);
                    matched.add(name == null ? object.getClass().getSimpleName() : name);
                }
                trace.add(RuleTrace.of(match.getRule().getName(), matched));
            }
        });

        try {
            session.execute(request.getFacts().asMap().values());
        } catch (RuleException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw RuleException.of(
                RuleCodes.RULE_EXECUTION_FAILED,
                RuleErrorCategory.TERMINAL,
                "Policy " + version + " failed while evaluating facts.",
                failure
            );
        }

        return RuleResult.builder(version)
            .output(context.getOutput())
            .warnings(context.getWarnings())
            .trace(trace)
            .build();
    }
}
