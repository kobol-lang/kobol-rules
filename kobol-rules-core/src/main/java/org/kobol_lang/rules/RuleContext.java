package org.kobol_lang.rules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mutable output port for one rule evaluation.
 *
 * <p>A policy declares this type as a global named {@code kobolContext}. Rules
 * emit named decisions and warnings through it. The adapter creates one context
 * per evaluation, so rule code never writes to shared state.
 *
 * <p>This type is not thread-safe. Do not share an instance across evaluations.
 */
public final class RuleContext {
    private final Map<String, Object> output = new LinkedHashMap<String, Object>();
    private final List<RuleWarning> warnings = new ArrayList<RuleWarning>();

    /** Emits or replaces one named decision value. */
    public void emit(String name, Object value) {
        output.put(
            Rules.text(name, "Decision name"),
            Rules.nonNull(value, "Decision value")
        );
    }

    /** Emits a warning without a rule name. */
    public void warn(String code, String message) {
        warnings.add(RuleWarning.of(code, message));
    }

    /** Emits a warning attributed to the firing rule. */
    public void warn(String ruleName, String code, String message) {
        warnings.add(RuleWarning.of(ruleName, code, message));
    }

    /** Frozen snapshot of emitted decisions in insertion order. */
    public Map<String, Object> getOutput() {
        return Collections.unmodifiableMap(
            new LinkedHashMap<String, Object>(output)
        );
    }

    /** Frozen snapshot of emitted warnings. */
    public List<RuleWarning> getWarnings() {
        return Collections.unmodifiableList(new ArrayList<RuleWarning>(warnings));
    }
}
