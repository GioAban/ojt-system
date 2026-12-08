package com.iodev.practicum.config;

import com.iodev.practicum.service.ArchivedSemesterGuard;
import com.iodev.practicum.service.SemesterArchivedException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Batch 24: ang naka-archive na semester ay read-only. Sa bawat write (hindi GET) ng coordinator, ng student at ng
 * public company-request link, binubuksan ang ArchivedSemesterGuard para sa request; ang student na nasa naka-archive
 * na semester ay hinaharangan agad (409, bago pa ma-upload ang file).
 * Hindi kasama (pinapayagan): ang mga account flow ng Batch 16–22 (sign-in, unang setup, privacy acknowledgement,
 * verify link, forgot/reset/change password, kumpirmasyon ng email, pagbasa ng notification) at ang account actions
 * ng coordinator (reset password, give login, disable, enable, verify, isa-isa o bulk).
 */
@Configuration
public class ArchivedSemesterGate implements WebMvcConfigurer {

    /** Mga write na account lang ang binabago: hindi binabantayan */
    static final List<Pattern> ALLOWED = List.of(
            // student
            Pattern.compile("^/api/student/privacy/acknowledge$"),
            Pattern.compile("^/api/student/change-password$"),
            Pattern.compile("^/api/student/password/set$"),
            Pattern.compile("^/api/student/notifications/read$"),
            Pattern.compile("^/api/student/profile/email(/confirm)?$"),
            // coordinator: account actions sa isang student
            Pattern.compile("^/api/coordinator/student-management/\\d+/(disable|enable|password|create-account"
                    + "|reset-password|reset-account|verify|verify-link|verify-email)$"),
            // coordinator: bulk na account actions lang (hindi ang archive, unarchive o fields)
            Pattern.compile("^/api/coordinator/student-management/bulk/(reset-password|disable|enable|verify"
                    + "|resend-link)$"),
            Pattern.compile("^/api/coordinator/notifications/read$"));

    private final JdbcTemplate jdbc;

    public ArchivedSemesterGate(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new Gate(jdbc))
                .addPathPatterns("/api/coordinator/**", "/api/student/**", "/api/public/company-requests/**");
    }

    static boolean allowed(String path) {
        for (Pattern p : ALLOWED) if (p.matcher(path).matches()) return true;
        return false;
    }

    record Gate(JdbcTemplate jdbc) implements HandlerInterceptor {
        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                throws Exception {
            String method = request.getMethod();
            if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) return true;
            String path = request.getRequestURI().substring(request.getContextPath().length());
            if (allowed(path)) return true;

            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            boolean student = auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_STUDENT".equals(a.getAuthority()));
            if (student && path.startsWith("/api/student/") && studentSemesterArchived(auth.getName())) {
                write(response, new SemesterArchivedException(SemesterArchivedException.CODE,
                        "This semester is archived. You can view and download your records, but you can't change them."));
                return false;
            }
            ArchivedSemesterGuard.begin();
            return true;
        }

        @Override
        public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
                                    Exception ex) {
            ArchivedSemesterGuard.end();
        }

        private boolean studentSemesterArchived(String email) {
            List<Boolean> r = jdbc.queryForList("select sem.is_archived from students s "
                    + "join semesters sem on sem.id = s.semester_id where s.email = ? order by s.id desc limit 1",
                    Boolean.class, email);
            return !r.isEmpty() && Boolean.TRUE.equals(r.get(0));
        }
    }

    /** Ang 409 {code, message} (pareho sa ApiErrorAdvice) */
    static void write(HttpServletResponse response, SemesterArchivedException e) throws java.io.IOException {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setContentType("application/json;charset=UTF-8");
        response.getOutputStream().write(ApiErrorAdvice.json(e).getBytes(StandardCharsets.UTF_8));
    }
}
