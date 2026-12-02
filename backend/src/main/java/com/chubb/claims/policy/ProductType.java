package com.chubb.claims.policy;

import java.time.Duration;

public enum ProductType {
    MOTOR(Duration.ofDays(5)),
    PROPERTY(Duration.ofDays(10));

    /** Target time from lodgement to decision. Drives sla_due_at and "overdue" in workload views. */
    private final Duration decisionSla;

    ProductType(Duration decisionSla) { this.decisionSla = decisionSla; }

    public Duration decisionSla() { return decisionSla; }
}
