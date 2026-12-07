package com.iodev.practicum.service;

import com.iodev.practicum.model.AppMigration;
import com.iodev.practicum.model.CompanyApplication;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.AppMigrationRepository;
import com.iodev.practicum.repository.CompanyApplicationRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Batch 19: isang beses lang, sa unang pag-start. Ang naiwang PENDING na application ay ginagawang RETIRED.
 * Walang dine-deploy, walang binabago sa student, walang binubura. Ang bawat coordinator na may naisara ay
 * may isang abiso na may bilang. Itinatala sa app_migrations para hindi na ulitin.
 */
@Service
public class RetirePendingApplications {

    public static final String MIGRATION = "b19-retire-pending-applications";
    public static final String REASON = "Closed: applying is now done by your coordinator.";
    public static final String TYPE = "APPLICATIONS_RETIRED";
    public static final String LINK = "/coordinator/students?placement=unplaced";

    /** retired = bilang ng naisara; coordinators = ilan ang naabisuhan. -1/-1 kapag nagawa na dati. */
    public record Outcome(int retired, int coordinators) {}

    private final AppMigrationRepository migrations;
    private final CompanyApplicationRepository applications;
    private final StudentRepository students;
    private final CoordinatorNotifier notifier;

    public RetirePendingApplications(AppMigrationRepository migrations, CompanyApplicationRepository applications,
                                     StudentRepository students, CoordinatorNotifier notifier) {
        this.migrations = migrations;
        this.applications = applications;
        this.students = students;
        this.notifier = notifier;
    }

    @Transactional
    public Outcome runOnce() {
        if (migrations.existsById(MIGRATION)) return new Outcome(-1, -1);

        List<CompanyApplication> pending = applications.findByStatusOrderByIdAsc(CompanyApplication.PENDING);
        Map<Long, Student> byId = new HashMap<>();
        for (Student s : students.findAllById(pending.stream().map(CompanyApplication::getStudentId).distinct().toList())) {
            byId.put(s.getId(), s);
        }
        LocalDateTime now = LocalDateTime.now();
        Map<Long, Integer> perCoordinator = new TreeMap<>();
        for (CompanyApplication a : pending) {
            a.setStatus(CompanyApplication.RETIRED);
            a.setReviewedAt(now);
            a.setDeclineReason(REASON);
            applications.save(a);
            Student s = byId.get(a.getStudentId());
            if (s != null && s.getCoordinator() != null) perCoordinator.merge(s.getCoordinator().getId(), 1, Integer::sum);
        }
        perCoordinator.forEach((coordinatorId, n) -> notifier.toCoordinator(coordinatorId, TYPE,
                "Student applications closed", message(n), LINK));

        migrations.save(new AppMigration(MIGRATION,
                pending.size() + " pending applications retired for " + perCoordinator.size() + " coordinators"));
        return new Outcome(pending.size(), perCoordinator.size());
    }

    static String message(int n) {
        return (n == 1 ? "1 pending application was" : n + " pending applications were")
                + " closed because students no longer apply. Nobody was placed. "
                + "You can place those students from the Students list.";
    }
}
