package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import jakarta.persistence.EntityManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** Maliit na tagagawa ng datos para sa mga test na gumagamit ng totoong MySQL (lahat ay naka-rollback) */
final class TestData {

    final EntityManager em;
    final String tag = UUID.randomUUID().toString().substring(0, 8);
    final Program program;

    TestData(EntityManager em) {
        this.em = em;
        Director director = new Director();
        director.setFullname("Test Director");
        director.setEmail("dir-" + tag + "@test.local");
        director.setPassword("x");
        em.persist(director);
        College college = new College();
        college.setDirector(director);
        college.setName("Test College " + tag);
        college.setAbbreviation("T" + tag);
        college.setDean("Dean");
        college.setIsArchived(false);
        em.persist(college);
        program = new Program();
        program.setCollege(college);
        program.setName("Test Program " + tag);
        program.setAbbreviation("P" + tag);
        program.setProgramHead("Head");
        program.setIsArchived(false);
        em.persist(program);
    }

    Semester semester(String name) {
        Semester s = new Semester();
        s.setSemester(name);
        s.setIsDefault(false);
        s.setIsArchived(false);
        em.persist(s);
        return s;
    }

    Coordinator coordinator(String name) {
        User u = new User();
        u.setFullname("Coordinator " + name);
        u.setEmail(name + "-" + tag + "@test.local");
        u.setPassword("x");
        u.setRoleAs(Role.COORDINATOR);
        u.setIsArchived(false);
        em.persist(u);
        Coordinator c = new Coordinator();
        c.setUser(u);
        c.setProgram(program);
        c.setType(CoordinatorType.STAFF);
        c.setEmployeeNumber("E-" + name + "-" + tag);
        em.persist(c);
        return c;
    }

    Company company(Coordinator c, Semester s, String name) {
        Company co = new Company();
        co.setCoordinator(c);
        co.setSemester(s);
        co.setName(name);
        co.setAddress("Address");
        co.setContactNumber("0900");
        co.setImsupFullname("Supervisor");
        co.setImsupPosition("Manager");
        co.setIsArchived(false);
        em.persist(co);
        return co;
    }

    Department department(Company co, String name) {
        Department d = new Department();
        d.setCompany(co);
        d.setName(name);
        d.setSlots(10);
        d.setStatus("approved");
        d.setIsArchived(false);
        em.persist(d);
        return d;
    }

    Student student(Coordinator c, Semester s, String number, String status, Department d) {
        Student st = new Student();
        st.setCoordinator(c);
        st.setSemester(s);
        st.setSubjectCode("X");
        st.setStudentNumber(number);
        st.setFirstname("Juan");
        st.setLastname("Cruz");
        st.setGender("Male");
        st.setEmail(number.toLowerCase() + "@test.local");
        st.setStatus(status);
        st.setDepartment(d);
        st.setRenderedHours(new BigDecimal("100"));
        st.setTrainingDuration(new BigDecimal("486"));
        st.setPassword("secret-hash-" + tag);
        st.setTemporaryPassword("temp-" + tag);
        st.setContact("09171234567");
        st.setAddress("Home address " + tag);
        st.setBirthday("2003-01-01");
        st.setIsArchived(false);
        st.setIsVerified(true);
        st.setMustChangePassword(false);
        em.persist(st);
        return st;
    }

    StudentRegistration registration(Coordinator c, Semester s, String status) {
        StudentRegistration r = new StudentRegistration();
        r.setCoordinator(c);
        r.setSemester(s);
        r.setStudentNumber("R-" + UUID.randomUUID().toString().substring(0, 8));
        r.setLastname("Reyes");
        r.setFirstname("Ana");
        r.setGender("Female");
        r.setCourse("BSIT 4A");
        r.setEmail(UUID.randomUUID() + "@test.local");
        r.setPasswordHash("registration-hash-" + tag);
        r.setStatus(status);
        em.persist(r);
        return r;
    }

    /** Inilalagay ang created_at ng registration sa nakaraan */
    void age(StudentRegistration r, int days) {
        em.flush();
        em.createNativeQuery("UPDATE student_registrations SET created_at = :t WHERE id = :id")
                .setParameter("t", LocalDateTime.now().minusDays(days)).setParameter("id", r.getId()).executeUpdate();
    }
}
