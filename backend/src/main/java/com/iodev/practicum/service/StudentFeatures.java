package com.iodev.practicum.service;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.StudentManagementRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;

/**
 * Mga bahagi ng student page na puwedeng itago ng coordinator sa Settings (para sa sarili niyang students lang):
 * ang online weekly report editor, ang online DTR maker, at ang pag-encode ng score sa evaluation.
 * Ang nakatago ay hindi binubura: ang draft at score ay nananatili at bumabalik kapag binuksan ulit.
 */
@Service
public class StudentFeatures {

    public static final String WEEKLY = "weekly";
    public static final String DTR = "dtr";
    public static final String EVAL = "eval";

    /** Kung alin ang nakikita ng student; lahat true kapag walang coordinator (gaya ng dati) */
    /** Batch 30: unsubmit = puwedeng bawiin ng student ang naipasa (false kapag "Don't allow students to unsubmit") */
    public record Features(boolean weeklyEditor, boolean dtrMaker, boolean evalEncoding, boolean unsubmit) {
        public static final Features ALL_ON = new Features(true, true, true, true);

        public Features(boolean weeklyEditor, boolean dtrMaker, boolean evalEncoding) {
            this(weeklyEditor, dtrMaker, evalEncoding, true);
        }

        public boolean allows(String feature) {
            return switch (feature) {
                case WEEKLY -> weeklyEditor;
                case DTR -> dtrMaker;
                case EVAL -> evalEncoding;
                default -> true;
            };
        }
    }

    @Autowired private StudentManagementRepository students;

    public static Features of(Student s) {
        Coordinator c = s == null ? null : s.getCoordinator();
        if (c == null) return Features.ALL_ON;
        return new Features(c.isStudentWeeklyEditor(), c.isStudentDtrMaker(), c.isStudentEvalEncoding(),
                !c.isStudentUnsubmitLocked());
    }

    /** Ayon sa email ng naka-login na student (pinakabagong account, gaya ng ibang student endpoint) */
    @Transactional(readOnly = true)
    public Features forStudentEmail(String email) {
        if (email == null) return Features.ALL_ON;
        Student s = students.findByEmail(email).stream().max(Comparator.comparing(Student::getId)).orElse(null);
        return of(s);
    }

    /** Ang mensahe kapag nakatago ang bahagi (403) */
    public static String offMessage(String feature) {
        return switch (feature) {
            case WEEKLY -> "Your coordinator turned off the online weekly report editor. "
                    + "Upload your signed weekly report instead.";
            case DTR -> "Your coordinator turned off the online DTR maker. Upload your signed DTR instead.";
            case EVAL -> "Your coordinator turned off score encoding. Just upload the signed copy.";
            default -> "This part is turned off by your coordinator.";
        };
    }
}
