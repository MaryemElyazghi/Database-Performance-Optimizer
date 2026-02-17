package com.dboptimizer.ml;

import com.dboptimizer.model.ExecutionPlan;
import com.dboptimizer.model.ExecutionPlan.WorkloadType;
import com.dboptimizer.model.IndexRecommendation;
import com.dboptimizer.model.PlanOperation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Index Recommendation Engine Tests")
class IndexRecommendationEngineTest {

    private IndexRecommendationEngine engine;
    private BottleneckDetector detector;

    @BeforeEach
    void setUp() {
        engine = new IndexRecommendationEngine();
        engine.initialize();
        detector = new BottleneckDetector();
        detector.initialize();
    }

    @Test
    @DisplayName("Should recommend index for full table scan with filter predicates")
    void shouldRecommendIndexForFullTableScan() {
        ExecutionPlan plan = createFullScanPlan();
        BottleneckDetector.BottleneckAnalysis analysis = detector.analyze(plan);

        List<IndexRecommendation> recommendations = engine.recommend(plan, analysis);

        assertFalse(recommendations.isEmpty(), "Should generate at least one recommendation");
        
        IndexRecommendation rec = recommendations.get(0);
        assertNotNull(rec.getTableName());
        assertNotNull(rec.getIndexColumns());
        assertNotNull(rec.getCreateStatement());
        assertTrue(rec.getConfidenceScore() > 0.0, "Confidence should be positive");
        assertTrue(rec.getEstimatedImprovementPct() > 0.0, "Improvement should be positive");
    }

    @Test
    @DisplayName("Should not recommend index for already indexed query")
    void shouldNotRecommendForIndexedQuery() {
        ExecutionPlan plan = createIndexedPlan();
        BottleneckDetector.BottleneckAnalysis analysis = detector.analyze(plan);

        List<IndexRecommendation> recommendations = engine.recommend(plan, analysis);

        // Indexed queries should produce fewer or no recommendations
        assertTrue(recommendations.size() <= 1, 
            "Indexed query should produce minimal recommendations");
    }

    @Test
    @DisplayName("Should avoid bitmap index for OLTP workload")
    void shouldAvoidBitmapForOltp() {
        ExecutionPlan plan = createFullScanPlan();
        plan.setWorkloadType(WorkloadType.OLTP);
        BottleneckDetector.BottleneckAnalysis analysis = detector.analyze(plan);

        List<IndexRecommendation> recommendations = engine.recommend(plan, analysis);

        for (IndexRecommendation rec : recommendations) {
            assertNotEquals(IndexRecommendation.IndexType.BITMAP, rec.getIndexType(),
                "OLTP workload should not get bitmap index recommendations");
        }
    }

    @Test
    @DisplayName("Should generate valid DDL in create statement")
    void shouldGenerateValidDDL() {
        ExecutionPlan plan = createFullScanPlan();
        BottleneckDetector.BottleneckAnalysis analysis = detector.analyze(plan);

        List<IndexRecommendation> recommendations = engine.recommend(plan, analysis);

        for (IndexRecommendation rec : recommendations) {
            String ddl = rec.getCreateStatement();
            assertNotNull(ddl);
            assertTrue(ddl.startsWith("CREATE"), "DDL should start with CREATE");
            assertTrue(ddl.contains("INDEX"), "DDL should contain INDEX");
            assertTrue(ddl.contains("ON"), "DDL should contain ON clause");
        }
    }

    @Test
    @DisplayName("Should include reasoning details")
    void shouldIncludeReasoningDetails() {
        ExecutionPlan plan = createFullScanPlan();
        BottleneckDetector.BottleneckAnalysis analysis = detector.analyze(plan);

        List<IndexRecommendation> recommendations = engine.recommend(plan, analysis);

        for (IndexRecommendation rec : recommendations) {
            assertNotNull(rec.getReasoningDetails(), "Should include reasoning details");
            assertTrue(rec.getReasoningDetails().contains("Cost-Benefit Analysis"),
                "Reasoning should include cost-benefit analysis");
        }
    }

    // ========== Helpers ==========

    private ExecutionPlan createFullScanPlan() {
        ExecutionPlan plan = ExecutionPlan.builder()
            .sqlHash("fullscan123")
            .sqlText("SELECT * FROM orders WHERE status = 'PENDING' AND created_date > SYSDATE - 30")
            .totalCost(25000.0)
            .estimatedRows(800000L)
            .actualRows(150000L)
            .elapsedTimeMs(3500.0)
            .bufferGets(400000L)
            .diskReads(80000L)
            .planDepth(1)
            .operationCount(2)
            .hasFullTableScan(true)
            .workloadType(WorkloadType.OLTP)
            .capturedAt(LocalDateTime.now())
            .build();

        plan.setOperations(List.of(
            PlanOperation.builder().executionPlan(plan).operationId(0).depth(0)
                .operationType("SELECT STATEMENT").cost(25000.0).cardinality(800000L).build(),
            PlanOperation.builder().executionPlan(plan).operationId(1).parentId(0).depth(1)
                .operationType("TABLE ACCESS FULL").objectOwner("APP_SCHEMA").objectName("ORDERS")
                .cost(24500.0).cardinality(800000L)
                .filterPredicates("\"ORDERS\".\"STATUS\" = 'PENDING' AND \"ORDERS\".\"CREATED_DATE\" > SYSDATE - 30")
                .build()
        ));

        return plan;
    }

    private ExecutionPlan createIndexedPlan() {
        ExecutionPlan plan = ExecutionPlan.builder()
            .sqlHash("indexed123")
            .sqlText("SELECT name FROM customers WHERE id = 100")
            .totalCost(3.0)
            .estimatedRows(1L)
            .actualRows(1L)
            .elapsedTimeMs(0.5)
            .bufferGets(4L)
            .diskReads(0L)
            .planDepth(2)
            .operationCount(3)
            .hasFullTableScan(false)
            .hasIndexScan(true)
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
                .accessPredicates("\"CUSTOMERS\".\"ID\" = 100").build()
        ));

        return plan;
    }
}
