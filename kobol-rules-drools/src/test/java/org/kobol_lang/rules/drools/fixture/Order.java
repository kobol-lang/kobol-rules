package org.kobol_lang.rules.drools.fixture;

/** Immutable order fact for rule fixtures. */
public final class Order {
    private final String id;
    private final long total;
    private final String currency;

    public Order(String id, long total, String currency) {
        this.id = id;
        this.total = total;
        this.currency = currency;
    }

    public String getId() {
        return id;
    }

    public long getTotal() {
        return total;
    }

    public String getCurrency() {
        return currency;
    }
}
