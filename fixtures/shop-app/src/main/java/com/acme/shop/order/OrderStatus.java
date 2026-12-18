package com.acme.shop.order;

public enum OrderStatus {
    OPEN(false),
    CLOSED(true);

    private final boolean terminal;

    OrderStatus(boolean terminal) {
        this.terminal = terminal;
    }

    public boolean isTerminal() {
        return terminal;
    }
}
