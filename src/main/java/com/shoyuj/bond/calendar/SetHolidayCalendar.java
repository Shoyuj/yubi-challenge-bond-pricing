package com.shoyuj.bond.calendar;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable {@link HolidayCalendar} backed by an in-memory {@link Set} of holiday dates plus weekends,
 * with optional coverage bounds and an O(1) precomputed hash code for cache keys.
 */
public final class SetHolidayCalendar implements HolidayCalendar {

    private final String name;
    private final Set<LocalDate> holidays;
    private final LocalDate coveredStart;
    private final LocalDate coveredEnd;
    private final int cachedHashCode;

    public SetHolidayCalendar(String name, Collection<LocalDate> holidays) {
        this(name, holidays, null, null);
    }

    public SetHolidayCalendar(
            String name,
            Collection<LocalDate> holidays,
            LocalDate coveredStart,
            LocalDate coveredEnd
    ) {
        this.name = Objects.requireNonNull(name, "name must not be null");
        Objects.requireNonNull(holidays, "holidays must not be null");
        if ((coveredStart == null) != (coveredEnd == null)) {
            throw new IllegalArgumentException("coveredStart and coveredEnd must both be null or both non-null");
        }
        if (coveredStart != null && coveredEnd.isBefore(coveredStart)) {
            throw new IllegalArgumentException("coveredEnd must not precede coveredStart");
        }
        this.holidays = Collections.unmodifiableSet(new HashSet<>(holidays));
        this.coveredStart = coveredStart;
        this.coveredEnd = coveredEnd;
        this.cachedHashCode = Objects.hash(this.name, this.holidays, this.coveredStart, this.coveredEnd);
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public boolean isHoliday(LocalDate date) {
        Objects.requireNonNull(date, "date must not be null");
        if (coveredStart != null && (date.isBefore(coveredStart) || date.isAfter(coveredEnd))) {
            throw new IllegalArgumentException(
                    "Date " + date + " is outside calendar " + name
                            + " coverage [" + coveredStart + ", " + coveredEnd + "]");
        }
        return holidays.contains(date);
    }

    @Override
    public Set<LocalDate> holidays() {
        return holidays;
    }

    @Override
    public LocalDate coveredStart() {
        return coveredStart;
    }

    @Override
    public LocalDate coveredEnd() {
        return coveredEnd;
    }

    @Override
    public int hashCode() {
        return cachedHashCode;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof SetHolidayCalendar other)) {
            return false;
        }
        return this.cachedHashCode == other.cachedHashCode
                && this.name.equals(other.name)
                && Objects.equals(this.coveredStart, other.coveredStart)
                && Objects.equals(this.coveredEnd, other.coveredEnd)
                && this.holidays.equals(other.holidays);
    }
}
