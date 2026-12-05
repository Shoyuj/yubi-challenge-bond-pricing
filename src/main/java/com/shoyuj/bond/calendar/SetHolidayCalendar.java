package com.shoyuj.bond.calendar;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable {@link HolidayCalendar} backed by an in-memory {@link Set} of holiday dates plus weekends.
 */
public final class SetHolidayCalendar implements HolidayCalendar {

    private final String name;
    private final Set<LocalDate> holidays;

    public SetHolidayCalendar(String name, Collection<LocalDate> holidays) {
        this.name = Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(holidays, "holidays must not be null");
        this.holidays = Collections.unmodifiableSet(new HashSet<>(holidays));
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public boolean isHoliday(LocalDate date) {
        Objects.requireNonNull(date, "date must not be null");
        return holidays.contains(date);
    }

    @Override
    public Set<LocalDate> holidays() {
        return holidays;
    }
}
