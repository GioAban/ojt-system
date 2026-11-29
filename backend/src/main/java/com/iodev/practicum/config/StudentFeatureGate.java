package com.iodev.practicum.config;

import com.iodev.practicum.service.StudentFeatures;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.charset.StandardCharsets;

/**
 * Hinaharangan (403) ang mga endpoint ng bahaging itinago ng coordinator sa Settings:
 * weekly-draft (lahat), dtr-draft (lahat), at ang pag-save ng score sa evaluation (PUT).
 * Nasa isang lugar para hindi kailangang galawin ang bawat controller. Ang X-Feature-Off ay nagsasabi kung alin.
 */
@Configuration
public class StudentFeatureGate implements WebMvcConfigurer {

    public static final String HEADER = "X-Feature-Off";

    @Autowired private StudentFeatures features;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new Gate(features, StudentFeatures.WEEKLY, false))
                .addPathPatterns("/api/student/weekly-draft/**");
        registry.addInterceptor(new Gate(features, StudentFeatures.DTR, false))
                .addPathPatterns("/api/student/dtr-draft/**");
        registry.addInterceptor(new Gate(features, StudentFeatures.EVAL, true))
                .addPathPatterns("/api/student/evaluations/**");
    }

    /** writesOnly = GET ay pinapayagan (pagbasa lang), ang pagbabago ang hinaharangan */
    record Gate(StudentFeatures features, String feature, boolean writesOnly) implements HandlerInterceptor {
        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                throws Exception {
            String method = request.getMethod();
            if ("OPTIONS".equals(method)) return true;
            if (writesOnly && ("GET".equals(method) || "HEAD".equals(method))) return true;
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            boolean student = auth != null && auth.isAuthenticated() && auth.getAuthorities().stream()
                    .anyMatch(a -> "ROLE_STUDENT".equals(a.getAuthority()));
            if (!student) return true; // ang SecurityConfig na ang bahala
            if (features.forStudentEmail(auth.getName()).allows(feature)) return true;

            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setHeader(HEADER, feature);
            response.setContentType("text/plain;charset=UTF-8");
            response.getOutputStream().write(StudentFeatures.offMessage(feature).getBytes(StandardCharsets.UTF_8));
            return false;
        }
    }
}
