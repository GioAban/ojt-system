package com.iodev.practicum.repository;

import com.iodev.practicum.model.Student;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Iisang kahulugan ng "deployed sa company" para sa Companies (Deployed students), Company information at sa Excel:
 * student ng coordinator sa semester na ito, hindi naka-archive, ang KASALUKUYANG department ay sa company na iyon,
 * at Deployed o Completed ang status. Ito rin ang "placed" ng Analytics at ng Dashboard (Deployed + Completed),
 * kaya pareho ang bilang ng lahat ng page.
 */
@Repository
public class DeploymentQueries {

    @PersistenceContext private EntityManager em;

    /** Deployed o Completed (gaya ng AnalyticsService.DEPLOYED) */
    public static boolean isDeployed(Student s) {
        String st = s.getStatus() == null ? "" : s.getStatus().trim().toLowerCase();
        return st.equals("deployed") || st.equals("completed");
    }

    /** May company (anumang status), hindi naka-archive; kasama ang department at company */
    public List<Student> placed(Long coordinatorId, Long semesterId) {
        return em.createQuery("select s from Student s join fetch s.department d join fetch d.company c "
                        + "where s.coordinator.id = :c and s.semester.id = :sem and s.isArchived = false "
                        + "order by s.lastname, s.firstname, s.id", Student.class)
                .setParameter("c", coordinatorId).setParameter("sem", semesterId).getResultList();
    }

    /** Deployed + Completed lang */
    public List<Student> deployed(Long coordinatorId, Long semesterId) {
        return placed(coordinatorId, semesterId).stream().filter(DeploymentQueries::isDeployed).toList();
    }

    /** company id → bilang ng deployed */
    public Map<Long, Long> deployedByCompany(Long coordinatorId, Long semesterId) {
        Map<Long, Long> out = new HashMap<>();
        for (Student s : deployed(coordinatorId, semesterId)) {
            out.merge(s.getDepartment().getCompany().getId(), 1L, Long::sum);
        }
        return out;
    }

    /** department id → bilang ng deployed */
    public Map<Long, Long> deployedByDepartment(Long coordinatorId, Long semesterId) {
        Map<Long, Long> out = new HashMap<>();
        for (Student s : deployed(coordinatorId, semesterId)) out.merge(s.getDepartment().getId(), 1L, Long::sum);
        return out;
    }
}
