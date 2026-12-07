package com.iodev.practicum.security;

import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.StudentManagementRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Ginagawang email ang inilagay sa login box. Kung may "@" ito, email na ito (coordinator, director,
 * o student). Kung wala, Student ID ito at kinukuha ang email ng student na may account.
 * Kapag walang nakita, ibinabalik ang inilagay para ang karaniwang "invalid credentials" ang lumabas.
 */
@Component
public class LoginIdentifierResolver {

    @Autowired private StudentManagementRepository students;

    public String resolveEmail(String identifier) {
        if (identifier == null) return null;
        String value = identifier.trim();
        if (value.isEmpty() || value.contains("@")) return value;

        List<Student> found = students.findLoginCandidates(value);
        return found.isEmpty() ? value : found.get(0).getEmail();
    }

    /**
     * Batch 16: ang mga student na susubukan sa student sign-in. May "@" = ayon sa email; wala = ayon sa Student ID
     * (hanggang 5, pinakabagong semester muna, para hindi mabagal ang BCrypt). Kasama ang na-import na wala pang
     * account at ang naka-archive/disable (sinasabi lang ang dahilan kapag tama ang password).
     */
    public List<Student> studentCandidates(String identifier) {
        if (identifier == null) return List.of();
        String value = identifier.trim();
        if (value.isEmpty()) return List.of();
        List<Student> found = value.contains("@") ? students.findByEmail(value) : students.findSignInCandidates(value);
        return found.stream()
                .filter(s -> s.isRegistered() || Student.IMPORTED.equals(s.effectiveAccountState())
                        || s.isWaitingVerification()) // Batch 22
                .limit(5)
                .toList();
    }
}
