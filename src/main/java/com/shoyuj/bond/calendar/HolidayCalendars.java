package com.shoyuj.bond.calendar;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Built-in immutable holiday calendars loaded from classpath data files.
 */
public final class HolidayCalendars {

    private static final HolidayCalendar WEEKENDS_ONLY = new SetHolidayCalendar("WEEKENDS_ONLY", Set.of());
    private static final HolidayCalendar INDIA = loadResource("IN", "/calendars/india-holidays.txt");
    private static final HolidayCalendar US = loadResource("US", "/calendars/us-holidays.txt");

    private HolidayCalendars() {
    }

    public static HolidayCalendar weekendsOnly() {
        return WEEKENDS_ONLY;
    }

    public static HolidayCalendar india() {
        return INDIA;
    }

    public static HolidayCalendar us() {
        return US;
    }

    public static HolidayCalendar of(String code) {
        if (code == null || code.isBlank()) {
            return WEEKENDS_ONLY;
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "IN", "INDIA", "MUMBAI", "RBI" -> INDIA;
            case "US", "USA", "SIFMA", "NYC", "NY" -> US;
            case "NONE", "WEEKENDS_ONLY", "TARGET_NONE" -> WEEKENDS_ONLY;
            default -> throw new IllegalArgumentException("Unknown holiday calendar: " + code);
        };
    }

    public static HolidayCalendar loadResource(String name, String resourcePath) {
        try (InputStream is = HolidayCalendars.class.getResourceAsStream(resourcePath)) {
            if (is == null) {
                throw new IllegalStateException("Missing calendar resource: " + resourcePath);
            }
            Set<LocalDate> dates = new HashSet<>();
            LocalDate coveredStart = null;
            LocalDate coveredEnd = null;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("# COVERAGE:")) {
                        String range = trimmed.substring("# COVERAGE:".length()).trim();
                        String[] parts = range.split("\\s+to\\s+");
                        if (parts.length == 2) {
                            coveredStart = LocalDate.parse(parts[0].trim());
                            coveredEnd = LocalDate.parse(parts[1].trim());
                        }
                        continue;
                    }
                    int hashIdx = line.indexOf('#');
                    String cleaned = (hashIdx >= 0 ? line.substring(0, hashIdx) : line).trim();
                    if (!cleaned.isEmpty()) {
                        dates.add(LocalDate.parse(cleaned));
                    }
                }
            }
            return new SetHolidayCalendar(name, dates, coveredStart, coveredEnd);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read calendar resource: " + resourcePath, e);
        }
    }
}
