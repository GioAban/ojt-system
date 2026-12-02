package com.iodev.practicum.service;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.PlacementDateChange;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentDepartmentHistory;
import com.iodev.practicum.repository.PlacementDateChangeRepository;
import com.iodev.practicum.repository.StudentDepartmentHistoryRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Iisang sumusulat ng petsa ng training (simula = students.start_training_date, katapusan = end_training_date).
 * Ginagamit ng Tracking (Period of training), DTR panel, Company information, bulk at ng report write-back.
 * 1. Sinusuri: wastong petsa (2000–2100) at hindi mas maaga ang katapusan sa simula.
 * 2. Isinusulat sa student (pareho pa rin ang kahulugan; lahat ng bumabasa ay gumagana pa rin).
 * 3. Kinokopya sa kasalukuyang panahon sa student_department_history (hindi ginagalaw ang mga saradong panahon).
 * 4. Itinatala ang bawat binagong petsa sa placement_date_changes (idinadagdag lang).
 * Ang mga petsang ito ay pang-display lang: hindi nito binabago ang hours (galing sa Checked na DTR) o kung saang
 * company napupunta ang DTR at weekly report (ayon sa started_at/ended_at ng kasaysayan).
 */
@Service
public class TrainingDatesService {

    /** Ilang araw bago ang bagong placement puwedeng magsimula ang training at kopyahin pa rin sa panahong iyon */
    public static final int CARRY_DAYS = 31;

    public static final String END_BEFORE_START = "End of training can't be before the start.";

    @Autowired private StudentRepository studentRepository;
    @Autowired private StudentDepartmentHistoryRepository historyRepository;
    @Autowired private PlacementDateChangeRepository changeRepository;
    @Autowired private PlacementHistory placementHistory;

    /** Simula lang (hindi ginagalaw ang katapusan) */
    public PreparedChange checkStart(Coordinator by, Student s, String raw, String reason) {
        LocalDate start = parse(raw);
        return prepare(by, s, start, s.getEndTrainingDate(), false, reason);
    }

    /** Simula at katapusan nang sabay (blangko = alisin) */
    public PreparedChange checkPeriod(Coordinator by, Student s, String fromRaw, String toRaw, String reason) {
        return prepare(by, s, parse(fromRaw), parse(toRaw), true, reason);
    }

    private PreparedChange prepare(Coordinator by, Student s, LocalDate start, LocalDate end, boolean withEnd,
                                   String reason) {
        String why = PlacementHistory.cleanReason(reason);
        // Ang ipinapakitang simula kapag walang start date ay ang deployed date (gaya ng TrainingPeriod.from)
        LocalDate shownStart = start != null ? start : parseStored(s.getDeployedDate());
        if (end != null && shownStart != null && end.isBefore(shownStart)) throw ActionException.bad(END_BEFORE_START);

        LocalDate storedStart = parseStored(s.getStartTrainingDate());
        String oldStart = storedStart != null ? storedStart.toString() : nz(s.getStartTrainingDate());
        String newStart = start == null ? "" : start.toString();
        String oldEnd = s.getEndTrainingDate() == null ? "" : s.getEndTrainingDate().toString();
        String newEnd = end == null ? "" : end.toString();
        boolean startChanged = !oldStart.equals(newStart);
        boolean endChanged = withEnd && !oldEnd.equals(newEnd);

        String label = withEnd ? "Period of training" : "Start of training";
        String oldShown = withEnd ? oldStart + " – " + oldEnd : oldStart;
        String newShown = withEnd ? newStart + " – " + newEnd : newStart;
        if (!startChanged && !endChanged) return new PreparedChange(label, oldShown, oldShown, 1, null);

        return new PreparedChange(label, oldShown, newShown, 1, () -> {
            s.setStartTrainingDate(start == null ? null : start.toString());
            if (withEnd) s.setEndTrainingDate(end);
            studentRepository.save(s);

            StudentDepartmentHistory current = placementHistory.current(s);
            if (current != null) {
                current.setTrainingStart(start);
                current.setTrainingEnd(s.getEndTrainingDate());
                historyRepository.save(current);
            }

            Long historyId = current == null ? null : current.getId();
            Long userId = by == null || by.getUser() == null ? null : by.getUser().getId();
            List<PlacementDateChange> log = new ArrayList<>();
            if (startChanged) {
                log.add(new PlacementDateChange(s.getId(), historyId, PlacementDateChange.START,
                        blankToNull(oldStart), blankToNull(newStart), userId, why));
            }
            if (endChanged) {
                log.add(new PlacementDateChange(s.getId(), historyId, PlacementDateChange.END,
                        blankToNull(oldEnd), blankToNull(newEnd), userId, why));
            }
            changeRepository.saveAll(log);
        });
    }

    /** Blangko = null; kung hindi, wastong petsa mula 2000 hanggang 2100 ("2026-02-10", may oras man o wala) */
    public static LocalDate parse(String raw) {
        String v = raw == null ? "" : raw.trim();
        if (v.isEmpty()) return null;
        try {
            LocalDate d = LocalDate.parse(v.length() > 10 ? v.substring(0, 10) : v);
            if (d.getYear() < 2000 || d.getYear() > 2100) {
                throw ActionException.bad("Please enter a year between 2000 and 2100.");
            }
            return d;
        } catch (DateTimeParseException e) {
            throw ActionException.bad("Date must look like 2026-02-10.");
        }
    }

    /** Ang naka-save na petsa (hal. "2026-02-10" o "2026-02-10 08:00:00"); null kapag wala o hindi mabasa */
    public static LocalDate parseStored(String raw) {
        if (raw == null || raw.length() < 10) return null;
        try {
            return LocalDate.parse(raw.substring(0, 10));
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String nz(String v) {
        return v == null ? "" : v.trim();
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v;
    }
}
