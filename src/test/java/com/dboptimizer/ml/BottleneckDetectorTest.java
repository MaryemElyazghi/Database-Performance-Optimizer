package com.dboptimizer.ml;

import com.dboptimizer.model.ExecutionPlan;
import com.dboptimizer.model.ExecutionPlan.WorkloadType;
import com.dboptimizer.model.PlanOperation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Bottleneck Detector ML Tests")
class BottleneckDetectorTest {

    private BottleneckDetector detector;

    @BeforeEach
    void setUp() {
        detector = new BottleneckDetector();
        detector.initialize();
    }

    @Test
    @DisplayName("Should detect full table scan as bottleneck")
    void shouldDetectFullTableScanBottleneck() {
        ExecutionPlan plan = createPlanWithFullTableScan();
        BottleneckDetector.BottleneckAnalysis analysis = detector.analyze(plan);

        assertNotNull(analysis);
        assertTrue(analysis.getOverallScore() > 0.2, 
            "Full table scan should produce bottleneck score > 0.2");
        assertNotEquals("none", analysis.getSeverity());
    }

    @Test
    @DisplayName("Should produce low bottleneck score for indexed query")
    void shouldProduceLowScoreForIndexedQuery() {
        ExecutionPlan plan = createOptimizedPlan();
        BottleneckDetector.BottleneckAnalysis analysis = detector.analyze(plan);

        assertNotNull(analysis);
        assertTrue(analysis.getOverallScore() < 0.5, 
            "Optimized query should have low bottleneck score");
    }

    @Test
    @DisplayName("Should extract correct number of features")
    void shouldExtractCorrectFeatures() {
        ExecutionPlan plan = createPlanWithFullTableScan();
        double[] features = detector.extractFeatures(plan);

        assertEquals(18, features.length, "Should extract 18 features");
    }

    @Test
    @DisplayName("Should detect cardinality estimation error")
    void shouldDetectCardinalityError() {
        ExecutionPlan plan = createPlanWithCardinalityError();
        BottleneckDetector.BottleneckAnalysis analysis = detector.analyze(plan);

        assertNotNull(analysis);
        assertTrue(analysis.getOverallScore() > 0.1, 
            "Cardinality error should contribute to bottleneck score");
    }

    @Test
    @DisplayName("Should handle empty operations list")
    void shouldHandleEmptyOperations() {
        ExecutionPlan plan = ExecutionPlan.builder()
            .sqlHash("test")
            .sqlText("SELECT 1 FROM DUAL")
            .totalCost(1.0)
            .estimatedRows(1L)
            .actualRows(1L)
            .elapsedTimeMs(0.1)
            .planDepth(0)
            .operationCount(0)
            .workloadType(WorkloadType.OLTP)
            .capturedAt(LocalDateTime.now())
            .build();

        BottleneckDetector.BottleneckAnalysis analysis = detector.analyze(plan);
        assertNotNull(analysis);
    }

    // ========== Helper Methods ==========

    private ExecutionPlan createPlanWithFullTableScan() {
        ExecutionPlan plan = ExecutionPlan.builder()
            .sqlHash("abc123")
            .sqlText("SELECT * FROM orders WHERE status = 'PENDING'")
            .totalCost(15000.0)
            .estimatedRows(500000L)
            .actualRows(100000L)
            .elapsedTimeMs(2500.0)
            .cpuTimeMs(1800.0)
            .bufferGets(250000L)
            .diskReads(50000L)
            .planDepth(2)
            .operationCount(3)
            .hasFullTableScan(true)
            .hasNestedLoop(false)
            .hasHashJoin(false)
            .hasSortMergeJoin(false)
            .hasIndexScan(false)
            .hasIndexRangeScan(false)
            .cardinalityEstimationError(4.0)
            .workloadType(WorkloadType.OLTP)
            .capturedAt(LocalDateTime.now())
            .build();

        PlanOperation fullScan = PlanOperation.builder()
            .executionPlan(plan)
            .operationId(1)
            .parentId(0)
            .depth(1)
            .operationType("TABLE ACCESS FULL")
            .objectName("ORDERS")
            .cost(14000.0)
            .cardinality(500000L)
            .filterPredicates("\"ORDERS\".\"STATUS\" = 'PENDING'")
            .build();

        plan.setOperations(List.of(
            PlanOperation.builder().executionPlan(plan).operationId(0).depth(0)
                .operationType("SELECT STATEMENT").cost(15000.0).cardinality(500000L).build(),
            fullScan
        ));

        return plan;
    }

    private ExecutionPlan createOptimizedPlan() {
        ExecutionPlan plan = ExecutionPlan.builder()
            .sqlHash("opt123")
            .sqlText("SELECT id, name FROM customers WHERE id = 42")
            .totalCost(3.0)
            .estimatedRows(1L)
            .actualRows(1L)
            .elapsedTimeMs(0.5)
            .cpuTimeMs(0.3)
            .bufferGets(4L)
            .diskReads(0L)
            .planDepth(2)
            .operationCount(3)
            .hasFullTableScan(false)
            .hasNestedLoop(false)
            .hasHashJoin(false)
            .hasIndexScan(true)
            .hasIndexRangeScan(false)
            .cardinalityEstimationError(0.0)
            .workloadType(WorkloadType.OLTP)
            .capturedAt(LocalDateTime.now())
            .build();

        plan.setOperations(List.of(
            PlanOperation.builder().executionPlan(plan).operationId(0).depth(0)
                .operationType("SELECT STATEMENT").cost(3.0).cardinality(1L).build(),
            PlanOperation.builder().executionPlan(plan).operationId(1).parentId(0).depth(1)
                .operationType("TABLE ACCESS").operationOptions("BY INDEX ROWID")
                .objectName("CUSTOMERS").cost(2.0).cardinality(1L).build(),
            PlanOperation.builder().executionPlan(plan).operationId(2).parentId(1).depth(2)
                .operationType("INDEX").operationOptions("UNIQUE SCAN")
                .objectName("PK_CUSTOMERS").cost(1.0).cardinality(1L)
                .accessPredicates("\"CUSTOMERS\".\"ID\" = 42").build()
        ));

        return plan;
    }

    private ExecutionPlan createPlanWithCardinalityError() {
        ExecutionPlan plan = ExecutionPlan.builder()
            .sqlHash("card123")
            .sqlText("SELECT * FROM products WHERE category = 'ELECTRONICS' AND price > 100")
            .totalCost(5000.0)
            .estimatedRows(100L)
            .actualRows(50000L) // 500x cardinality error
            .elapsedTimeMs(800.0)
            .bufferGets(80000L)
            .diskReads(15000L)
            .planDepth(1)
            .operationCount(2)
            .hasFullTableScan(true)
            .cardinalityEstimationError(499.0)
            .workloadType(WorkloadType.MIXED)
            .capturedAt(LocalDateTime.now())
            .build();

        plan.setOperations(List.of(
            PlanOperation.builder().executionPlan(plan).operationId(0).depth(0)
                .operationType("SELECT STATEMENT").cost(5000.0).cardinality(100L).build(),
            PlanOperation.builder().executionPlan(plan).operationId(1).parentId(0).depth(1)
                .operationType("TABLE ACCESS FULL").objectName("PRODUCTS")
                .cost(4900.0).cardinality(100L)
                .filterPredicates("\"PRODUCTS\".\"CATEGORY\" = 'ELECTRONICS' AND \"PRODUCTS\".\"PRICE\" > 100")
                .build()
        ));

        return plan;
    }
}
