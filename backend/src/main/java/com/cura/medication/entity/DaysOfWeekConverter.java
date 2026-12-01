package com.cura.medication.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.time.DayOfWeek;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Stores a set of weekdays as {@code "MON,WED,FRI"} (Monday-first order). An empty set or every day is stored
 * as NULL, meaning "every day".
 */
@Converter
public class DaysOfWeekConverter implements AttributeConverter<Set<DayOfWeek>, String> {

    @Override
    public String convertToDatabaseColumn(Set<DayOfWeek> days) {
        if (days == null || days.isEmpty() || days.size() == 7) {
            return null;
        }
        return EnumSet.copyOf(days).stream()
                .map(d -> d.name().substring(0, 3))
                .collect(Collectors.joining(","));
    }

    @Override
    public Set<DayOfWeek> convertToEntityAttribute(String value) {
        if (value == null || value.isBlank()) {
            return EnumSet.noneOf(DayOfWeek.class);
        }
        EnumSet<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        for (String token : value.split(",")) {
            String t = token.trim().toUpperCase(Locale.ROOT);
            Arrays.stream(DayOfWeek.values())
                    .filter(d -> d.name().startsWith(t) && t.length() >= 3)
                    .findFirst()
                    .ifPresent(days::add);
        }
        return days;
    }
}
