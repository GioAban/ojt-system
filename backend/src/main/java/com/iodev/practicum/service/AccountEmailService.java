package com.iodev.practicum.service;

import com.iodev.practicum.repository.DirectorRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.repository.UserRepository;
import org.springframework.stereotype.Service;

import java.util.Locale;

/**
 * Iisang tuntunin: isang email, isang account sa buong sistema. Tinitingnan ang users (coordinator/staff),
 * directors at students (kasama ang archived at revoked).
 * Batch 16: hindi na binibilang ang registrations (wala nang naghihintay pagkatapos ng RegistrationRetirement).
 * Trim at lower-case ang paghahambing, kaya hindi umaasa sa collation ng database.
 */
@Service
public class AccountEmailService {

    /** Parehong mensahe sa lahat ng endpoint (409) */
    public static final String IN_USE = "This email is already in use.";

    /** Ang account na ine-edit, para hindi nito harangan ang sarili niyang email */
    public record Exclude(Long userId, Long studentId) {
        public static final Exclude NONE = new Exclude(null, null);

        public static Exclude user(Long id) { return new Exclude(id, null); }
        public static Exclude student(Long id) { return new Exclude(null, id); }
    }

    private final UserRepository users;
    private final DirectorRepository directors;
    private final StudentManagementRepository students;

    public AccountEmailService(UserRepository users, DirectorRepository directors,
                               StudentManagementRepository students) {
        this.users = users;
        this.directors = directors;
        this.students = students;
    }

    public static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /** True kapag may ibang account na gumagamit ng email; walang laman = false */
    public boolean inUse(String email, Exclude self) {
        String e = normalize(email);
        if (e.isEmpty()) return false;
        Exclude x = self == null ? Exclude.NONE : self;

        boolean user = x.userId() == null
                ? users.emailInUse(e)
                : users.emailInUseExcluding(e, x.userId());
        if (user) return true;
        if (directors.emailInUse(e)) return true;
        boolean student = x.studentId() == null
                ? students.emailExists(e)
                : students.emailExistsExcluding(e, x.studentId());
        return student;
    }
}
