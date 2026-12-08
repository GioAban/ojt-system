package com.iodev.practicum.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.sql.Timestamp;

// Batch 24: read-only kapag naka-archive ang semester (ArchivedSemesterGuard)
@jakarta.persistence.EntityListeners(com.iodev.practicum.service.ArchivedSemesterGuard.class)
@Entity
@Table(name = "signed_evaluation_criteria_scores",
       uniqueConstraints = @UniqueConstraint(
           name = "signed_eval_criteria_unique",
           columnNames = {"signed_evaluation_id", "evaluation_criteria_id"}
       ))
public class SignedEvaluationCriteriaScore {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "signed_evaluation_id", nullable = false)
    private SignedEvaluation signedEvaluation;

    @ManyToOne
    @JoinColumn(name = "evaluation_criteria_id", nullable = false)
    private EvaluationCriteria evaluationCriteria;

    @Column(precision = 5, scale = 2)
    private BigDecimal score;

    @org.hibernate.annotations.CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @org.hibernate.annotations.UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;

    // Kopya ng criterion nang i-score (snapshot): hindi nagbabago kahit baguhin ng coordinator ang criteria.
    // Null sa mga score bago nagkaroon nito; ang orihinal na criteria row ang ginagamit (hindi ito binabago).
    @Column(name = "criterion_name")
    private String criterionName;

    @Column(name = "criterion_category")
    private String criterionCategory;

    @Column(name = "criterion_weight", precision = 5, scale = 2)
    private BigDecimal criterionWeight;

    @Column(name = "criterion_max_score", precision = 6, scale = 2)
    private BigDecimal criterionMaxScore;

    @Column(name = "criterion_sort_order")
    private Integer criterionSortOrder;

    public SignedEvaluationCriteriaScore() {}

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public SignedEvaluation getSignedEvaluation() { return signedEvaluation; }
    public void setSignedEvaluation(SignedEvaluation signedEvaluation) { this.signedEvaluation = signedEvaluation; }

    public EvaluationCriteria getEvaluationCriteria() { return evaluationCriteria; }
    public void setEvaluationCriteria(EvaluationCriteria evaluationCriteria) { this.evaluationCriteria = evaluationCriteria; }

    public BigDecimal getScore() { return score; }
    public void setScore(BigDecimal score) { this.score = score; }

    public Timestamp getCreatedAt() { return createdAt; }
    public void setCreatedAt(Timestamp createdAt) { this.createdAt = createdAt; }

    public Timestamp getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Timestamp updatedAt) { this.updatedAt = updatedAt; }

    public String getCriterionName() { return criterionName; }
    public void setCriterionName(String criterionName) { this.criterionName = criterionName; }
    public String getCriterionCategory() { return criterionCategory; }
    public void setCriterionCategory(String criterionCategory) { this.criterionCategory = criterionCategory; }
    public BigDecimal getCriterionWeight() { return criterionWeight; }
    public void setCriterionWeight(BigDecimal criterionWeight) { this.criterionWeight = criterionWeight; }
    public BigDecimal getCriterionMaxScore() { return criterionMaxScore; }
    public void setCriterionMaxScore(BigDecimal criterionMaxScore) { this.criterionMaxScore = criterionMaxScore; }
    public Integer getCriterionSortOrder() { return criterionSortOrder; }
    public void setCriterionSortOrder(Integer criterionSortOrder) { this.criterionSortOrder = criterionSortOrder; }
}
