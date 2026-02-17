package com.dboptimizer.controller;

import com.dboptimizer.dto.ApiDtos.*;
import com.dboptimizer.service.ExecutionPlanService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * REST API for SQL query analysis, bottleneck detection,
 * and index recommendation management.
 */
@RestController
@RequestMapping("/api/v1/analysis")
@RequiredArgsConstructor
@Tag(name = "Query Analysis", description = "SQL execution plan analysis and optimization")
@CrossOrigin(origins = "*")
public class AnalysisController {

    private final ExecutionPlanService executionPlanService;

    @PostMapping("/analyze")
    @Operation(summary = "Analyze a SQL query",
        description = "Captures execution plan, detects bottlenecks using ML, and generates index recommendations")
    public ResponseEntity<AnalysisResult> analyzeQuery(@Valid @RequestBody AnalyzeQueryRequest request) {
        AnalysisResult result = executionPlanService.analyzeQuery(request);
        return ResponseEntity.ok(result);
    }

    @PostMapping("/batch")
    @Operation(summary = "Batch analyze multiple SQL queries")
    public CompletableFuture<ResponseEntity<List<AnalysisResult>>> batchAnalyze(
            @Valid @RequestBody BatchAnalyzeRequest request) {
        return executionPlanService.batchAnalyze(request)
            .thenApply(ResponseEntity::ok);
    }

    @GetMapping("/plan/{sqlHash}")
    @Operation(summary = "Get analysis results by SQL hash")
    public ResponseEntity<ExecutionPlanResponse> getAnalysis(@PathVariable String sqlHash) {
        return executionPlanService.getAnalysisBySqlHash(sqlHash)
            .map(ResponseEntity::ok)
            .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/recommendations")
    @Operation(summary = "Get top index recommendations")
    public ResponseEntity<List<IndexRecommendationResponse>> getRecommendations(
            @RequestParam(defaultValue = "0.7") double minConfidence) {
        return ResponseEntity.ok(executionPlanService.getTopRecommendations(minConfidence));
    }

    @PostMapping("/recommendations/{id}/validate")
    @Operation(summary = "Validate an index recommendation")
    public ResponseEntity<IndexRecommendationResponse> validateRecommendation(@PathVariable Long id) {
        return ResponseEntity.ok(executionPlanService.validateRecommendation(id));
    }
}
