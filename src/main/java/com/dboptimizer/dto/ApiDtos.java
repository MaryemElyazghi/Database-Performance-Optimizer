package com.dboptimizer.dto;

import com.dboptimizer.model.ExecutionPlan.WorkloadType;
import com.dboptimizer.model.IndexRecommendation.IndexType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import java.time.LocalDateTime;
import java.util.List;

public class ApiDtos {

    // ========== Request DTOs ==========

    @Data
    @NoArgsConstructor @AllArgsConstructor
    @Builder
    public static class AnalyzeQueryRequest {
        @NotBlank(message = "SQL text is required")
        private String sqlText;
        private WorkloadType workloadType;
        private boolean includeRecommendations = true;
    }

    @Data
    @NoArgsConstructor @AllArgsConstructor
    @Builder
    public static class BatchAnalyzeRequest {
        @NotNull(message = "SQL list is required")
        private List<String> sqlTexts;
        private WorkloadType workloadType;
    }

    @Data
    @NoArgsConstructor @AllArgsConstructor
    public static class IndexValidationRequest {
        @NotNull
        private Long recommendationId;
        private boolean dryRun = true;
    }

    // ========== Response DTOs ==========

    @Data
    @NoArgsConstructor @AllArgsConstructor
    @Builder
    public static class ExecutionPlanResponse {
        private Long id;
        private String sqlHash;
        private String sqlText;
        private Double totalCost;
        private Long estimatedRows;
        private Long actualRows;
        private Double elapsedTimeMs;
        private Double cardinalityEstimationError;
        private WorkloadType workloadType;
        private String analysisStatus;
        private Double bottleneckScore;
        private String bottleneckDetails;
        private LocalDateTime capturedAt;
        private List<PlanOperationResponse> operations;
        private List<IndexRecommendationResponse> recommendations;
    }

    @Data
    @NoArgsConstructor @AllArgsConstructor
    @Builder
    public static class PlanOperationResponse {
        private Integer operationId;
        private Integer parentId;
        private Integer depth;
        private String operationType;
        private String operationOptions;
        private String objectName;
        private Double cost;
        private Long cardinality;
        private String accessPredicates;
        private String filterPredicates;
        private Double costContribution;
        private Boolean isBottleneck;
        private String bottleneckReason;
    }

    @Data
    @NoArgsConstructor @AllArgsConstructor
    @Builder
    public static class IndexRecommendationResponse {
        private Long id;
        private String tableName;
        private String indexColumns;
        private IndexType indexType;
        private String createStatement;
        private Double confidenceScore;
        private Double estimatedImprovementPct;
        private Long estimatedStorageCost;
        private Double estimatedDmlOverhead;
        private Integer affectedQueryCount;
        private String reasoningDetails;
        private String status;
    }

    @Data
    @NoArgsConstructor @AllArgsConstructor
    @Builder
    public static class AnalysisResult {
        private ExecutionPlanResponse plan;
        private List<IndexRecommendationResponse> recommendations;
        private PerformanceSummary summary;
    }

    @Data
    @NoArgsConstructor @AllArgsConstructor
    @Builder
    public static class PerformanceSummary {
        private Double queryTimeMs;
        private Double estimatedOptimizedTimeMs;
        private Double improvementPct;
        private Integer bottleneckCount;
        private List<String> topBottlenecks;
        private Integer recommendationCount;
        private String overallHealthScore; // A, B, C, D, F
    }

    @Data
    @NoArgsConstructor @AllArgsConstructor
    @Builder
    public static class DashboardStats {
        private Long totalQueriesAnalyzed;
        private Long totalRecommendations;
        private Long appliedRecommendations;
        private Double avgImprovementPct;
        private Double avgConfidenceScore;
        private List<TopQueryInfo> slowestQueries;
        private List<TopQueryInfo> mostImprovedQueries;
        private BufferPoolInfo bufferPoolInfo;
    }

    @Data
    @NoArgsConstructor @AllArgsConstructor
    @Builder
    public static class TopQueryInfo {
        private String sqlHash;
        private String sqlTextPreview;
        private Double elapsedTimeMs;
        private Double improvementPct;
    }

    @Data
    @NoArgsConstructor @AllArgsConstructor
    @Builder
    public static class BufferPoolInfo {
        private Double hitRatio;
        private Long totalSize;
        private Long freeBuffers;
        private String healthStatus;
    }

    @Data
    @NoArgsConstructor @AllArgsConstructor
    @Builder
    public static class ModelMetrics {
        private String modelName;
        private Double accuracy;
        private Double precision;
        private Double recall;
        private Double f1Score;
        private Integer trainingDataSize;
        private LocalDateTime lastTrainedAt;
    }
}
