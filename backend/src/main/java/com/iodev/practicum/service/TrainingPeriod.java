package com.iodev.practicum.service;

import com.iodev.practicum.model.Student;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * Period of training. From = start_training_date (o ang deployed date kapag wala).
 * To = end_training_date; kapag wala at Completed na ang student, ang completed date.
 * Walang tuntunin sa pagkakasunod (gaya ng completion date): anumang wastong petsa ay tinatanggap.
 */
public final class TrainingPeriod {

    private TrainingPeriod() {}

    /** Blangko = alisin (null); kung hindi, wastong petsa mula 2000 hanggang 2100 */
    public static LocalDate parseOptional(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            LocalDate d = LocalDate.parse(raw.trim().length() > 10 ? raw.trim().substring(0, 10) : raw.trim());
            if (d.getYear() < 2000 || d.getYear() > 2100) {
                throw ActionException.bad("Please enter a year between 2000 and 2100.");
            }
            return d;
        } catch (DateTimeParseException e) {
            throw ActionException.bad("Date must look like 2026-02-10.");
        }
    }

    public static String from(Student s) {
        return CompanyInfoService.startDate(s);
    }

    /** Ang itinakdang "to"; kapag wala at Completed na, ang completed date */
    public static String to(Student s) {
        if (s.getEndTrainingDate() != null) return s.getEndTrainingDate().toString();
        if ("completed".equalsIgnoreCase(s.getStatus() == null ? "" : s.getStatus().trim())) {
            String c = s.getCompletedDate();
            return c == null || c.length() < 10 ? null : c.substring(0, 10);
        }
        return null;
    }
}
