package com.sarkarifit.recruitment.entity;

import java.time.LocalDate;

public enum ApplicationStatus {
    UPCOMING,
    OPEN,
    CLOSED,
    UNKNOWN;

    public static ApplicationStatus at(LocalDate opensOn, LocalDate closesOn, LocalDate today) {
        if (opensOn != null && opensOn.isAfter(today)) {
            return UPCOMING;
        }
        if (closesOn != null && closesOn.isBefore(today)) {
            return CLOSED;
        }
        return opensOn == null || closesOn == null ? UNKNOWN : OPEN;
    }
}
