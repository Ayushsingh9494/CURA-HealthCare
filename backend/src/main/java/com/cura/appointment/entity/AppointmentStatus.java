package com.cura.appointment.entity;

/** Lifecycle status of an appointment. */
public enum AppointmentStatus {
    PENDING,
    CONFIRMED,
    CANCELLED,
    COMPLETED,
    NO_SHOW;

    /** Whether an appointment in this status may still be cancelled. */
    public boolean isCancellable() {
        return this == PENDING || this == CONFIRMED;
    }
}
