package com.modeltech.datamasteryhub.modules.course.enums;

import java.time.Duration;

/** Unité du délai laissé pour rendre un travail. */
public enum AssignmentDueUnit {
    HOURS(Duration.ofHours(1), 720),    // 30 jours au plus
    DAYS(Duration.ofDays(1), 180);

    private final Duration unit;
    private final int maxAmount;

    AssignmentDueUnit(Duration unit, int maxAmount) {
        this.unit = unit;
        this.maxAmount = maxAmount;
    }

    public int maxAmount() {
        return maxAmount;
    }

    public Duration of(int amount) {
        return unit.multipliedBy(amount);
    }
}
