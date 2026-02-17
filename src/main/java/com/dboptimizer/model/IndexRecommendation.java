package com.dboptimizer.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * ML-generated index recommendation with cost-benefit analysis.
 * Tracks recommendation lifecycle from suggestion through implementation.
 */
@Entity
@Table(name = "index_recommendations", indexes = {
    @Index(name = "idx_rec_table", columnList = "tableName"),
    @Index(name = "idx_rec_confidence", columnList = "confidenceScore"),
    @Index(name = "idx_rec_status", columnList = "status")
})
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class IndexRecommendation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "execution_plan_id")
    private ExecutionPlan executionPlan;

    @Column(nullable = false)
    private String schemaName;

    @Column(nullable = false)
    private String tableName;

    /**
     * Comma-separated list of column names for the recommended index.
     */
    @Column(nullable = false)
    private String indexColumns;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IndexType indexType;

    /**
     * Full DDL statement for creating the recommended index.
     */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String createStatement;

    /**
     * ML confidence score (0.0 - 1.0) for this recommendation.
     */
    @Column(nullable = false)
    private Double confidenceScore;

    /**
     * Estimated query time improvement percentage.
     */
    private Double estimatedImprovementPct;

    /**
     * Estimated storage cost in bytes for the new index.
     */
    private Long estimatedStorageCost;

    /**
     * Estimated DML overhead factor (1.0 = no overhead, 2.0 = double).
     */
    private Double estimatedDmlOverhead;

    /**
     * Number of queries that would benefit from this index.
     */
    private Integer affectedQueryCount;

    @Column(columnDefinition = "TEXT")
    private String reasoningDetails;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private RecommendationStatus status = RecommendationStatus.SUGGESTED;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime appliedAt;

    private Double actualImprovementPct;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    public enum IndexType {
        BTREE,
        BITMAP,
        COMPOSITE,
        FUNCTION_BASED,
        PARTIAL,
        COVERING,
        REVERSE_KEY
    }

    public enum RecommendationStatus {
        SUGGESTED,
        VALIDATED,
        APPROVED,
        APPLIED,
        REJECTED,
        REVERTED
    }
}
