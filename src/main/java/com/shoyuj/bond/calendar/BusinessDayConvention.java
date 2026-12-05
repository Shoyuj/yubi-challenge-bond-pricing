package com.shoyuj.bond.calendar;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Objects;

/**
 * Standard business-day date adjustment conventions.
 */
public enum BusinessDayConvention {

    /**
     * Do not adjust non-business days.
     */
    UNADJUSTED {
        @Override
        public LocalDate adjust(LocalDate date, HolidayCalendar calendar) {
            Objects.requireNonNull(date, "date must not be null");
            return date;
        }
    },

    /**
     * Move forward to the next business day.
     */
    FOLLOWING {
        @Override
        public LocalDate adjust(LocalDate date, HolidayCalendar calendar) {
            Objects.requireNonNull(date, "date must not be null");
            Objects.requireNonNull(calendar, "calendar must not be null");
            LocalDate d = date;
            while (!calendar.isBusinessDay(d)) {
                d = d.plusDays(1);
            }
            return d;
        }
    },

    /**
     * Move forward to the next business day unless that crosses into a new month,
     * in which case move backward to the preceding business day.
     */
    MODIFIED_FOLLOWING {
        @Override
        public LocalDate adjust(LocalDate date, HolidayCalendar calendar) {
            Objects.requireNonNull(date, "date must not be null");
            Objects.requireNonNull(calendar, "calendar must not be null");
            LocalDate next = FOLLOWING.adjust(date, calendar);
            if (next.getMonthValue() != date.getMonthValue()) {
                return PRECEDING.adjust(date, calendar);
            }
            return next;
        }
    },

    /**
     * Move backward to the preceding business day.
     */
    PRECEDING {
        @Override
        public LocalDate adjust(LocalDate date, HolidayCalendar calendar) {
            Objects.requireNonNull(date, "date must not be null");
            Objects.requireNonNull(calendar, "calendar must not be null");
            LocalDate d = date;
            while (!calendar.isBusinessDay(d)) {
                d = d.minusDays(1);
            }
            return d;
        }
    };

    public abstract LocalDate adjust(LocalDate date, HolidayCalendar calendar);

    public static BusinessDayConvention fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Business day convention must not be blank");
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
        return switch (normalized) {
            case "UNADJUSTED", "NONE" -> UNADJUSTED;
            case "FOLLOWING", "F" -> FOLLOWING;
            case "MODIFIED_FOLLOWING", "MODFOLLOWING", "MF" -> MODIFIED_FOLLOWING;
            case "PRECEDING", "P" -> PRECEDING;
            default -> throw new IllegalArgumentException("Unknown business day convention: " + code);
        };
    }
}
