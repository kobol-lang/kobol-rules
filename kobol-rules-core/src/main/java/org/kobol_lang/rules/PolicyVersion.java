package org.kobol_lang.rules;

/**
 * Immutable identity of one rule policy.
 *
 * <p>The name identifies the policy family, for example {@code customer-
 * eligibility}. The version identifies one compiled revision inside that
 * family. A result always carries the version that produced it, so a decision
 * stays explainable after a reload.
 */
public final class PolicyVersion {
    private final String name;
    private final String version;

    private PolicyVersion(String name, String version) {
        this.name = Rules.text(name, "Policy name");
        this.version = Rules.text(version, "Policy version");
    }

    public static PolicyVersion of(String name, String version) {
        return new PolicyVersion(name, version);
    }

    public String getName() {
        return name;
    }

    public String getVersion() {
        return version;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof PolicyVersion)) {
            return false;
        }
        PolicyVersion that = (PolicyVersion) other;
        return name.equals(that.name) && version.equals(that.version);
    }

    @Override
    public int hashCode() {
        return 31 * name.hashCode() + version.hashCode();
    }

    @Override
    public String toString() {
        return name + "@" + version;
    }
}
