package com.shoyuj.bond.calendar;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

/**
 * Business-day and holiday calendar contract.
 * Implementations must be immutable and thread-safe.
 */
public interface HolidayCalendar {

    /**
     * Human-readable calendar identifier (e.g., "IN", "US", "WEEKENDS_ONLY").
     */
    String name();

    /**
     * Returns {@code true} if {@code date} is an exchange/bank holiday (excluding weekends).
     *
     * @throws IllegalArgumentException if the calendar has bounded coverage and {@code date} lies outside it
     */
    boolean isHoliday(LocalDate date);

    /**
     * Returns the immutable set of explicit holiday dates.
     */
    Set<LocalDate> holidays();

    /**
     * First date covered by this calendar, or {@code null} if unbounded.
     */
    default LocalDate coveredStart() {
        return null;
    }

    /**
     * Last date covered by this calendar, or {@code null} if unbounded.
     */
    default LocalDate coveredEnd() {
        return null;
    }

    /**
     * Returns {@code true} if {@code date} falls on Saturday or Sunday.
     */
    default boolean isWeekend(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        return dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY;
    }

    /**
     * Returns {@code true} if {@code date} is neither a weekend nor a holiday.
     */
    default boolean isBusinessDay(LocalDate date) {
        return !isWeekend(date) && !isHoliday(date);
    }
}
