package com.dboptimizer.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * Historical query performance metrics collected from Oracle V$ views.
 * Used for trend analysis and ML model training data.
 */
@Entity
@Table(name = "query_metrics", indexes = {
    @Index(name = "idx_qm_sql_hash", columnList = "sqlHash"),
    @Index(name = "idx_qm_collected", columnList = "collectedAt")
})
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class QueryMetrics {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 64)
    private String sqlHash;

    @Column(columnDefinition = "TEXT")
    private String sqlText;

    private Long executions;

    private Double avgElapsedTimeMs;

    private Double maxElapsedTimeMs;

    private Double minElapsedTimeMs;

    private Double avgCpuTimeMs;

    private Double avgBufferGets;

    private Double avgDiskReads;

    private Double avgRowsProcessed;

    private Long totalBufferGets;

    private Long totalDiskReads;

    /**
     * Buffer cache hit ratio for this query.
     */
    private Double bufferCacheHitRatio;

    /**
     * Parse-to-execute ratio indicating hard/soft parse behavior.
     */
    private Double parseRatio;

    /**
     * Cluster wait time indicating RAC contention.
     */
    private Double clusterWaitTimeMs;

    /**
     * Concurrency wait time.
     */
    private Double concurrencyWaitTimeMs;

    /**
     * Application wait time.
     */
    private Double applicationWaitTimeMs;

    @Column(nullable = false)
    private LocalDateTime collectedAt;

    @PrePersist
    protected void onCreate() {
        if (collectedAt == null) collectedAt = LocalDateTime.now();
    }
}
