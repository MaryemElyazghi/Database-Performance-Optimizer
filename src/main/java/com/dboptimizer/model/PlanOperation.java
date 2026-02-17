package com.dboptimizer.model;

import jakarta.persistence.*;
import lombok.*;

/**
 * Represents a single operation node within an Oracle execution plan tree.
 * Maps to V$SQL_PLAN entries with enriched metrics.
 */
@Entity
@Table(name = "plan_operations", indexes = {
    @Index(name = "idx_op_type", columnList = "operationType"),
    @Index(name = "idx_op_object", columnList = "objectName")
})
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class PlanOperation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "execution_plan_id", nullable = false)
    private ExecutionPlan executionPlan;

    @Column(nullable = false)
    private Integer operationId;

    private Integer parentId;

    @Column(nullable = false)
    private Integer depth;

    @Column(nullable = false)
    private String operationType;

    private String operationOptions;

    private String objectOwner;

    private String objectName;

    private String objectType;

    private Double cost;

    private Long cardinality;

    private Long bytes;

    private String accessPredicates;

    private String filterPredicates;

    private Double cpuCost;

    private Double ioCost;

    private Double tempSpace;

    private String partitionStart;

    private String partitionStop;

    /**
     * ML-computed contribution score (0.0 - 1.0)
     * indicating how much this operation contributes to overall query cost.
     */
    private Double costContribution;

    /**
     * Whether this operation is flagged as a potential bottleneck.
     */
    @Builder.Default
    private Boolean isBottleneck = false;

    private String bottleneckReason;
}
