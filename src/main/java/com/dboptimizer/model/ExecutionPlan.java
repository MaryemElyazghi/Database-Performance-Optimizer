package com.dboptimizer.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Represents a captured SQL execution plan from Oracle Database.
 * Stores the full plan tree with cost metrics for ML analysis.
 */
@Entity
@Table(name = "execution_plans", indexes = {
    @Index(name = "idx_plan_sql_hash", columnList = "sqlHash"),
    @Index(name = "idx_plan_captured_at", columnList = "capturedAt"),
    @Index(name = "idx_plan_status", columnList = "analysisStatus")
})
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class ExecutionPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String sqlHash;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String sqlText;

    @Column(columnDefinition = "TEXT")
    private String planJson;

    @Column(nullable = false)
    private Double totalCost;

    @Column(nullable = false)
    private Long estimatedRows;

    @Column(nullable = false)
    private Long actualRows;

    private Long estimatedBytes;

    @Column(nullable = false)
    private Double elapsedTimeMs;

    private Double cpuTimeMs;

    private Long bufferGets;

    private Long diskReads;

    private Long physicalWrites;

    @Column(nullable = false)
    private Integer planDepth;

    @Column(nullable = false)
    private Integer operationCount;

    private Boolean hasFullTableScan;

    private Boolean hasNestedLoop;

    private Boolean hasHashJoin;

    private Boolean hasSortMergeJoin;

    private Boolean hasIndexScan;

    private Boolean hasIndexRangeScan;

    private Double cardinalityEstimationError;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WorkloadType workloadType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private AnalysisStatus analysisStatus = AnalysisStatus.PENDING;

    private Double bottleneckScore;

    @Column(columnDefinition = "TEXT")
    private String bottleneckDetails;

    @Column(nullable = false)
    private LocalDateTime capturedAt;

    private LocalDateTime analyzedAt;

    @OneToMany(mappedBy = "executionPlan", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<PlanOperation> operations = new ArrayList<>();

    @OneToMany(mappedBy = "executionPlan", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<IndexRecommendation> recommendations = new ArrayList<>();

    @PrePersist
    protected void onCreate() {
        if (capturedAt == null) capturedAt = LocalDateTime.now();
    }

    public enum WorkloadType {
        OLTP, OLAP, MIXED
    }

    public enum AnalysisStatus {
        PENDING, ANALYZING, COMPLETED, FAILED
    }
}
