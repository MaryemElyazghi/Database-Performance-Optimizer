package com.dboptimizer.service;

import com.dboptimizer.dto.ApiDtos.*;
import com.dboptimizer.ml.BottleneckDetector;
import com.dboptimizer.ml.BottleneckDetector.BottleneckAnalysis;
import com.dboptimizer.ml.IndexRecommendationEngine;
import com.dboptimizer.model.ExecutionPlan;
import com.dboptimizer.model.ExecutionPlan.AnalysisStatus;
import com.dboptimizer.model.ExecutionPlan.WorkloadType;
import com.dboptimizer.model.IndexRecommendation;
import com.dboptimizer.model.PlanOperation;
import com.dboptimizer.repository.ExecutionPlanRepository;
import com.dboptimizer.repository.IndexRecommendationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Core service orchestrating SQL analysis, bottleneck detection,
 * and index recommendation workflows.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ExecutionPlanService {

    private final ExecutionPlanRepository planRepository;
    private final IndexRecommendationRepository recommendationRepository;
    private final OracleQueryService oracleQueryService;
    private final BottleneckDetector bottleneckDetector;
    private final IndexRecommendationEngine indexRecommendationEngine;

    /**
     * Analyze a SQL query: capture execution plan, detect bottlenecks, generate recommendations.
     */
    @Transactional
    public AnalysisResult analyzeQuery(AnalyzeQueryRequest request) {
        log.info("Analyzing query: {}", truncateSql(request.getSqlText()));

        // Step 1: Generate SQL hash for deduplication
        String sqlHash = generateSqlHash(request.getSqlText());

        // Step 2: Capture execution plan from Oracle
        ExecutionPlan plan = captureExecutionPlan(request.getSqlText(), sqlHash, request.getWorkloadType());

        // Step 3: ML Bottleneck Detection
        plan.setAnalysisStatus(AnalysisStatus.ANALYZING);
        planRepository.save(plan);

        BottleneckAnalysis bottleneckAnalysis = bottleneckDetector.analyze(plan);
        plan.setBottleneckScore(bottleneckAnalysis.getOverallScore());
        plan.setBottleneckDetails(formatBottleneckDetails(bottleneckAnalysis));

        // Mark bottleneck operations
        for (var bn : bottleneckAnalysis.getOperationBottlenecks()) {
            plan.getOperations().stream()
                .filter(op -> Objects.equals(op.getOperationId(), bn.getOperationId()))
                .findFirst()
                .ifPresent(op -> {
                    op.setIsBottleneck(true);
                    op.setBottleneckReason(String.join("; ", bn.getReasons()));
                    op.setCostContribution(bn.getScore());
                });
        }

        // Step 4: Generate Index Recommendations
        List<IndexRecommendation> recommendations = new ArrayList<>();
        if (request.isIncludeRecommendations()) {
            recommendations = indexRecommendationEngine.recommend(plan, bottleneckAnalysis);
            for (IndexRecommendation rec : recommendations) {
                rec.setExecutionPlan(plan);
            }
            plan.setRecommendations(recommendations);
        }

        // Step 5: Complete analysis
        plan.setAnalysisStatus(AnalysisStatus.COMPLETED);
        plan.setAnalyzedAt(LocalDateTime.now());
        planRepository.save(plan);

        log.info("Analysis complete for SQL hash {}. Bottleneck score: {}, Recommendations: {}", 
            sqlHash, bottleneckAnalysis.getOverallScore(), recommendations.size());

        return buildAnalysisResult(plan, recommendations, bottleneckAnalysis);
    }

    /**
     * Batch analyze multiple SQL queries.
     */
    @Async
    public CompletableFuture<List<AnalysisResult>> batchAnalyze(BatchAnalyzeRequest request) {
        List<AnalysisResult> results = request.getSqlTexts().stream()
            .map(sql -> {
                try {
                    return analyzeQuery(AnalyzeQueryRequest.builder()
                        .sqlText(sql)
                        .workloadType(request.getWorkloadType())
                        .includeRecommendations(true)
                        .build());
                } catch (Exception e) {
                    log.error("Failed to analyze SQL: {}", truncateSql(sql), e);
                    return null;
                }
            })
            .filter(Objects::nonNull)
            .collect(Collectors.toList());

        return CompletableFuture.completedFuture(results);
    }

    /**
     * Get analysis history with pagination.
     */
    @Cacheable(value = "analysisHistory", key = "#sqlHash")
    public Optional<ExecutionPlanResponse> getAnalysisBySqlHash(String sqlHash) {
        return planRepository.findBySqlHash(sqlHash)
            .map(this::toExecutionPlanResponse);
    }

    /**
     * Get top recommendations sorted by confidence.
     */
    public List<IndexRecommendationResponse> getTopRecommendations(double minConfidence) {
        return recommendationRepository.findHighConfidenceRecommendations(minConfidence)
            .stream()
            .map(this::toRecommendationResponse)
            .collect(Collectors.toList());
    }

    /**
     * Validate a recommendation by estimating its impact.
     */
    @Transactional
    public IndexRecommendationResponse validateRecommendation(Long recommendationId) {
        IndexRecommendation rec = recommendationRepository.findById(recommendationId)
            .orElseThrow(() -> new RuntimeException("Recommendation not found: " + recommendationId));

        // Validate against existing indexes (deduplication)
        List<IndexRecommendation> duplicates = recommendationRepository
            .findDuplicateRecommendations(rec.getTableName(), rec.getIndexColumns());
        
        if (duplicates.size() > 1) {
            rec.setStatus(IndexRecommendation.RecommendationStatus.REJECTED);
            rec.setReasoningDetails(rec.getReasoningDetails() + 
                "\n\nREJECTED: Duplicate index recommendation already exists.");
        } else {
            rec.setStatus(IndexRecommendation.RecommendationStatus.VALIDATED);
        }

        recommendationRepository.save(rec);
        return toRecommendationResponse(rec);
    }

    // ========== Private Methods ==========

    private ExecutionPlan captureExecutionPlan(String sqlText, String sqlHash, WorkloadType workloadType) {
        // Attempt to get real execution plan from Oracle
        OracleQueryService.PlanCapture capture = oracleQueryService.captureExecutionPlan(sqlText);

        ExecutionPlan plan = ExecutionPlan.builder()
            .sqlHash(sqlHash)
            .sqlText(sqlText)
            .planJson(capture.getPlanJson())
            .totalCost(capture.getTotalCost())
            .estimatedRows(capture.getEstimatedRows())
            .actualRows(capture.getActualRows())
            .elapsedTimeMs(capture.getElapsedTimeMs())
            .cpuTimeMs(capture.getCpuTimeMs())
            .bufferGets(capture.getBufferGets())
            .diskReads(capture.getDiskReads())
            .planDepth(capture.getPlanDepth())
            .operationCount(capture.getOperations().size())
            .hasFullTableScan(capture.isHasFullTableScan())
            .hasNestedLoop(capture.isHasNestedLoop())
            .hasHashJoin(capture.isHasHashJoin())
            .hasSortMergeJoin(capture.isHasSortMergeJoin())
            .hasIndexScan(capture.isHasIndexScan())
            .hasIndexRangeScan(capture.isHasIndexRangeScan())
            .cardinalityEstimationError(capture.getCardinalityError())
            .workloadType(workloadType != null ? workloadType : WorkloadType.MIXED)
            .analysisStatus(AnalysisStatus.PENDING)
            .build();

        // Convert plan operations
        List<PlanOperation> operations = capture.getOperations().stream()
            .map(op -> PlanOperation.builder()
                .executionPlan(plan)
                .operationId(op.getOperationId())
                .parentId(op.getParentId())
                .depth(op.getDepth())
                .operationType(op.getOperationType())
                .operationOptions(op.getOptions())
                .objectOwner(op.getObjectOwner())
                .objectName(op.getObjectName())
                .objectType(op.getObjectType())
                .cost(op.getCost())
                .cardinality(op.getCardinality())
                .bytes(op.getBytes())
                .accessPredicates(op.getAccessPredicates())
                .filterPredicates(op.getFilterPredicates())
                .cpuCost(op.getCpuCost())
                .ioCost(op.getIoCost())
                .tempSpace(op.getTempSpace())
                .build())
            .collect(Collectors.toList());

        plan.setOperations(operations);
        return plan;
    }

    private AnalysisResult buildAnalysisResult(ExecutionPlan plan, 
                                                List<IndexRecommendation> recommendations,
                                                BottleneckAnalysis analysis) {
        List<IndexRecommendationResponse> recResponses = recommendations.stream()
            .map(this::toRecommendationResponse)
            .collect(Collectors.toList());

        double estimatedOptTime = plan.getElapsedTimeMs();
        if (!recommendations.isEmpty()) {
            double maxImprovement = recommendations.stream()
                .mapToDouble(r -> r.getEstimatedImprovementPct() != null ? r.getEstimatedImprovementPct() : 0)
                .max().orElse(0);
            estimatedOptTime = plan.getElapsedTimeMs() * (1 - maxImprovement / 100);
        }

        List<String> topBottlenecks = analysis.getOperationBottlenecks().stream()
            .limit(3)
            .flatMap(bn -> bn.getReasons().stream())
            .collect(Collectors.toList());

        PerformanceSummary summary = PerformanceSummary.builder()
            .queryTimeMs(plan.getElapsedTimeMs())
            .estimatedOptimizedTimeMs(Math.round(estimatedOptTime * 100.0) / 100.0)
            .improvementPct(Math.round(((plan.getElapsedTimeMs() - estimatedOptTime) / plan.getElapsedTimeMs()) * 10000.0) / 100.0)
            .bottleneckCount(analysis.getOperationBottlenecks().size())
            .topBottlenecks(topBottlenecks)
            .recommendationCount(recommendations.size())
            .overallHealthScore(computeHealthScore(analysis.getOverallScore()))
            .build();

        return AnalysisResult.builder()
            .plan(toExecutionPlanResponse(plan))
            .recommendations(recResponses)
            .summary(summary)
            .build();
    }

    private String computeHealthScore(double bottleneckScore) {
        if (bottleneckScore < 0.1) return "A";
        if (bottleneckScore < 0.3) return "B";
        if (bottleneckScore < 0.5) return "C";
        if (bottleneckScore < 0.7) return "D";
        return "F";
    }

    private String formatBottleneckDetails(BottleneckAnalysis analysis) {
        StringBuilder sb = new StringBuilder();
        sb.append("Severity: ").append(analysis.getSeverity()).append("\n");
        sb.append("Score: ").append(String.format("%.3f", analysis.getOverallScore())).append("\n\n");

        for (var bn : analysis.getOperationBottlenecks()) {
            sb.append("Operation #").append(bn.getOperationId())
              .append(" (").append(bn.getOperationType()).append("):\n");
            for (String reason : bn.getReasons()) {
                sb.append("  - ").append(reason).append("\n");
            }
        }

        if (!analysis.getRecommendations().isEmpty()) {
            sb.append("\nRecommendations:\n");
            for (String rec : analysis.getRecommendations()) {
                sb.append("  → ").append(rec).append("\n");
            }
        }

        return sb.toString();
    }

    // ========== Mapping Methods ==========

    private ExecutionPlanResponse toExecutionPlanResponse(ExecutionPlan plan) {
        return ExecutionPlanResponse.builder()
            .id(plan.getId())
            .sqlHash(plan.getSqlHash())
            .sqlText(plan.getSqlText())
            .totalCost(plan.getTotalCost())
            .estimatedRows(plan.getEstimatedRows())
            .actualRows(plan.getActualRows())
            .elapsedTimeMs(plan.getElapsedTimeMs())
            .cardinalityEstimationError(plan.getCardinalityEstimationError())
            .workloadType(plan.getWorkloadType())
            .analysisStatus(plan.getAnalysisStatus().name())
            .bottleneckScore(plan.getBottleneckScore())
            .bottleneckDetails(plan.getBottleneckDetails())
            .capturedAt(plan.getCapturedAt())
            .operations(plan.getOperations().stream()
                .map(op -> PlanOperationResponse.builder()
                    .operationId(op.getOperationId())
                    .parentId(op.getParentId())
                    .depth(op.getDepth())
                    .operationType(op.getOperationType())
                    .operationOptions(op.getOperationOptions())
                    .objectName(op.getObjectName())
                    .cost(op.getCost())
                    .cardinality(op.getCardinality())
                    .accessPredicates(op.getAccessPredicates())
                    .filterPredicates(op.getFilterPredicates())
                    .costContribution(op.getCostContribution())
                    .isBottleneck(op.getIsBottleneck())
                    .bottleneckReason(op.getBottleneckReason())
                    .build())
                .collect(Collectors.toList()))
            .recommendations(plan.getRecommendations().stream()
                .map(this::toRecommendationResponse)
                .collect(Collectors.toList()))
            .build();
    }

    private IndexRecommendationResponse toRecommendationResponse(IndexRecommendation rec) {
        return IndexRecommendationResponse.builder()
            .id(rec.getId())
            .tableName(rec.getTableName())
            .indexColumns(rec.getIndexColumns())
            .indexType(rec.getIndexType())
            .createStatement(rec.getCreateStatement())
            .confidenceScore(rec.getConfidenceScore())
            .estimatedImprovementPct(rec.getEstimatedImprovementPct())
            .estimatedStorageCost(rec.getEstimatedStorageCost())
            .estimatedDmlOverhead(rec.getEstimatedDmlOverhead())
            .affectedQueryCount(rec.getAffectedQueryCount())
            .reasoningDetails(rec.getReasoningDetails())
            .status(rec.getStatus().name())
            .build();
    }

    private String generateSqlHash(String sql) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String normalized = sql.trim().replaceAll("\\s+", " ").toUpperCase();
            byte[] hash = digest.digest(normalized.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString().substring(0, 32);
        } catch (Exception e) {
            return String.valueOf(sql.hashCode());
        }
    }

    private String truncateSql(String sql) {
        return sql.length() > 100 ? sql.substring(0, 100) + "..." : sql;
    }
}
