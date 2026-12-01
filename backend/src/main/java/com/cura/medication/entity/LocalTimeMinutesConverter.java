package com.cura.medication.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.time.LocalTime;

/**
 * Stores a wall-clock time of day as minutes after midnight (0-1439).
 *
 * <p>Why not a SQL {@code TIME}: the application sets {@code hibernate.jdbc.time_zone=UTC} so that timestamps are
 * stored in UTC, and Hibernate applies the same conversion to {@code TIME} values. A reminder entered for 21:30 in
 * India was stored as 16:00 and would fire 5.5 hours early on a server running in UTC. An integer is never converted.
 */
@Converter
public class LocalTimeMinutesConverter implements AttributeConverter<LocalTime, Integer> {

    @Override
    public Integer convertToDatabaseColumn(LocalTime time) {
        return time == null ? null : time.getHour() * 60 + time.getMinute();
    }

    @Override
    public LocalTime convertToEntityAttribute(Integer minutes) {
        return minutes == null ? null : LocalTime.of(minutes / 60, minutes % 60);
    }
}
