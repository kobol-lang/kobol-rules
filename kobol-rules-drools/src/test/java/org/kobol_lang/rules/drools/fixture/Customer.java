package org.kobol_lang.rules.drools.fixture;

/** Immutable customer fact for rule fixtures. */
public final class Customer {
    private final String id;
    private final String tier;
    private final int age;
    private final boolean verified;

    public Customer(String id, String tier, int age, boolean verified) {
        this.id = id;
        this.tier = tier;
        this.age = age;
        this.verified = verified;
    }

    public String getId() {
        return id;
    }

    public String getTier() {
        return tier;
    }

    public int getAge() {
        return age;
    }

    public boolean isVerified() {
        return verified;
    }
}
