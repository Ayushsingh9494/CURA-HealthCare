package com.cura.medication.entity;

/** State of one reminder occurrence's delivery. */
public enum DeliveryStatus {
    /** Claimed by the scheduler; the provider is being called. */
    SENDING,
    SENT,
    FAILED
}
