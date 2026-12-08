package com.iodev.practicum.security;

import com.iodev.practicum.model.Director;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.User;
import com.iodev.practicum.repository.DirectorRepository;
import com.iodev.practicum.repository.StudentRepository;
import com.iodev.practicum.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.*;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DirectorRepository directorRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        User user = userRepository.findByEmail(email).orElse(null);
        if (user != null) {
            return new AccountDetails(user.getEmail(), user.getPassword(),
                    !Boolean.TRUE.equals(user.getIsArchived()),
                    List.of(new SimpleGrantedAuthority("ROLE_" + user.getRoleAs().name())),
                    user.getPasswordChangedAt());
        }

        Director director = directorRepository.findByEmail(email).orElse(null);
        if (director != null) {
            // Batch 27: kasama ang password_changed_at para hindi na tanggapin ang token ng ibang device pagkapalit
            // ng password (null = gaya ng dati)
            return new AccountDetails(director.getEmail(), director.getPassword(), true,
                    List.of(new SimpleGrantedAuthority("ROLE_DIRECTOR")),
                    director.getPasswordChangedAt());
        }

        Student student = studentRepository.findByEmail(email).orElse(null);
        // Batch 14: ang Not registered (datos lang) ay hindi makaka-login, at hindi rin gagana ang lumang JWT nito
        // Batch 16: ang naka-disable at ang may pansamantalang password pa ay walang session (setup token lang)
        if (student != null && !Boolean.TRUE.equals(student.getIsArchived()) && student.isRegistered()
                && !student.isDisabled() && !student.hasTemporaryPassword()) {
            return new AccountDetails(student.getEmail(), student.getPassword(), true,
                    List.of(new SimpleGrantedAuthority("ROLE_STUDENT")),
                    student.getPasswordChangedAt());
        }

        // Batch 24: walang row kahit saan (hal. binura ng reset ng semester): iba ang sagot ng JwtAuthFilter
        if (student == null) throw new AccountGoneException("No account found with email: " + email);
        throw new UsernameNotFoundException("No account found with email: " + email);
    }
}