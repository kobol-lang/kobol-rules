package org.kobol_lang.rules;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/** One fired rule and the external facts that matched it. */
public final class RuleTrace {
    private final String ruleName;
    private final List<String> matchedFacts;

    private RuleTrace(String ruleName, Collection<String> matchedFacts) {
        this.ruleName = Rules.text(ruleName, "Rule name");
        List<String> names = new ArrayList<String>();
        if (matchedFacts != null) {
            for (String fact : matchedFacts) {
                names.add(Rules.text(fact, "Matched fact name"));
            }
        }
        Collections.sort(names);
        this.matchedFacts = Collections.unmodifiableList(names);
    }

    public static RuleTrace of(String ruleName, Collection<String> matchedFacts) {
        return new RuleTrace(ruleName, matchedFacts);
    }

    public String getRuleName() {
        return ruleName;
    }

    /** Sorted, immutable fact names. */
    public List<String> getMatchedFacts() {
        return matchedFacts;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RuleTrace)) {
            return false;
        }
        RuleTrace that = (RuleTrace) other;
        return ruleName.equals(that.ruleName) && matchedFacts.equals(that.matchedFacts);
    }

    @Override
    public int hashCode() {
        return 31 * ruleName.hashCode() + matchedFacts.hashCode();
    }

    @Override
    public String toString() {
        return "RuleTrace{ruleName=" + ruleName + ", matchedFacts=" + matchedFacts + '}';
    }
}
