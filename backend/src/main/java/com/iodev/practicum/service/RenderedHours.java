package com.iodev.practicum.service;

import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.SignedDtrRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Batch 30: ang IISANG paraan ng pagkuwenta ng students.rendered_hours: ang kabuuan ng oras ng lahat ng Checked na DTR
 * ng student, kinukuwenta ulit mula sa simula (walang dagdag-bawas). Tinatawag saanman nagbabago ang oras o ang status
 * ng DTR: pag-check / pagbalik ng coordinator (review, tracking, bulk) at ang pag-unsubmit ng student.
 */
@Service
public class RenderedHours {

    private final SignedDtrRepository signedDtrs;
    private final StudentRepository students;

    public RenderedHours(SignedDtrRepository signedDtrs, StudentRepository students) {
        this.signedDtrs = signedDtrs;
        this.students = students;
    }

    /** Kinukuwenta at itinatakda (hindi pa sine-save) */
    public BigDecimal apply(Student student) {
        BigDecimal total = signedDtrs.totalHours(student.getId());
        BigDecimal rounded = (total == null ? BigDecimal.ZERO : total).setScale(2, RoundingMode.HALF_UP);
        student.setRenderedHours(rounded);
        return rounded;
    }

    /** Kinukuwenta, itinatakda at sine-save */
    public BigDecimal recompute(Student student) {
        BigDecimal rounded = apply(student);
        students.save(student);
        return rounded;
    }
}
