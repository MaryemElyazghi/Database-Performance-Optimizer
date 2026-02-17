package com.dboptimizer.ml;

import com.dboptimizer.model.ExecutionPlan;
import com.dboptimizer.model.PlanOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import weka.classifiers.trees.RandomForest;
import weka.core.*;

import jakarta.annotation.PostConstruct;
import java.util.*;
import java.util.stream.Collectors;

/**
 * ML-powered bottleneck detector using Random Forest classification.
 * 
 * Features extracted from execution plans:
 * - Operation type distribution
 * - Cost distribution across plan nodes
 * - Cardinality estimation accuracy
 * - I/O metrics (buffer gets, disk reads)
 * - Plan tree depth and complexity
 * 
 * Model predicts a bottleneck score (0.0 - 1.0) and identifies
 * the specific operations causing performance degradation.
 */
@Component
@Slf4j
public class BottleneckDetector {

    private RandomForest classifier;
    private Instances trainingDataset;
    private boolean modelTrained = false;

    // Feature names for the ML model
    private static final String[] FEATURE_NAMES = {
        "total_cost", "operation_count", "plan_depth",
        "full_table_scan_count", "nested_loop_count", "hash_join_count",
        "sort_merge_count", "index_scan_count", "index_range_scan_count",
        "cardinality_error_ratio", "buffer_gets_per_row", "disk_reads_per_row",
        "max_operation_cost_ratio", "avg_cost_per_operation",
        "filter_predicate_count", "access_predicate_count",
        "temp_space_usage", "estimated_vs_actual_row_ratio"
    };

    @PostConstruct
    public void initialize() {
        initializeModel();
        trainWithSyntheticData();
    }

    private void initializeModel() {
        classifier = new RandomForest();
        classifier.setNumIterations(100);
        classifier.setMaxDepth(10);
        classifier.setNumFeatures(8);

        ArrayList<Attribute> attributes = new ArrayList<>();
        for (String featureName : FEATURE_NAMES) {
            attributes.add(new Attribute(featureName));
        }
        // Class attribute: bottleneck severity (0 = none, 1 = low, 2 = medium, 3 = high, 4 = critical)
        attributes.add(new Attribute("bottleneck_class", 
            List.of("none", "low", "medium", "high", "critical")));

        trainingDataset = new Instances("ExecutionPlanFeatures", attributes, 0);
        trainingDataset.setClassIndex(attributes.size() - 1);
    }

    /**
     * Train the model with synthetic data representing known bottleneck patterns.
     * In production, this would be replaced with historical labeled data.
     */
    private void trainWithSyntheticData() {
        Random random = new Random(42);
        int sampleSize = 5000;

        for (int i = 0; i < sampleSize; i++) {
            double[] features = generateSyntheticSample(random);
            String label = classifyBottleneck(features);

            Instance instance = new DenseInstance(FEATURE_NAMES.length + 1);
            instance.setDataset(trainingDataset);
            for (int j = 0; j < FEATURE_NAMES.length; j++) {
                instance.setValue(j, features[j]);
            }
            instance.setClassValue(label);
            trainingDataset.add(instance);
        }

        try {
            classifier.buildClassifier(trainingDataset);
            modelTrained = true;
            log.info("Bottleneck detector model trained with {} samples", sampleSize);
        } catch (Exception e) {
            log.error("Failed to train bottleneck detector model", e);
        }
    }

    /**
     * Analyze an execution plan and return bottleneck predictions.
     */
    public BottleneckAnalysis analyze(ExecutionPlan plan) {
        if (!modelTrained) {
            log.warn("Model not trained, returning rule-based analysis");
            return ruleBasedAnalysis(plan);
        }

        double[] features = extractFeatures(plan);
        
        try {
            Instance instance = new DenseInstance(FEATURE_NAMES.length + 1);
            instance.setDataset(trainingDataset);
            for (int i = 0; i < features.length; i++) {
                instance.setValue(i, features[i]);
            }

            double[] distribution = classifier.distributionForInstance(instance);
            int predictedClass = (int) classifier.classifyInstance(instance);
            String severity = trainingDataset.classAttribute().value(predictedClass);
            
            // Calculate bottleneck score from distribution
            double score = distribution[2] * 0.25 + distribution[3] * 0.5 + distribution[4] * 1.0;
            score = Math.min(1.0, score);

            // Identify specific bottleneck operations
            List<OperationBottleneck> operationBottlenecks = identifyOperationBottlenecks(plan, features);

            return BottleneckAnalysis.builder()
                .overallScore(score)
                .severity(severity)
                .classDistribution(distribution)
                .operationBottlenecks(operationBottlenecks)
                .featureImportance(getFeatureImportance(features))
                .recommendations(generateBottleneckRecommendations(operationBottlenecks, plan))
                .build();
                
        } catch (Exception e) {
            log.error("ML prediction failed, falling back to rule-based analysis", e);
            return ruleBasedAnalysis(plan);
        }
    }

    /**
     * Extract feature vector from an execution plan.
     */
    public double[] extractFeatures(ExecutionPlan plan) {
        List<PlanOperation> ops = plan.getOperations();
        double[] features = new double[FEATURE_NAMES.length];

        features[0] = plan.getTotalCost();
        features[1] = plan.getOperationCount();
        features[2] = plan.getPlanDepth();

        // Count operation types
        Map<String, Long> opTypeCounts = ops.stream()
            .collect(Collectors.groupingBy(PlanOperation::getOperationType, Collectors.counting()));

        features[3] = opTypeCounts.getOrDefault("TABLE ACCESS FULL", 0L);
        features[4] = opTypeCounts.getOrDefault("NESTED LOOPS", 0L);
        features[5] = opTypeCounts.getOrDefault("HASH JOIN", 0L);
        features[6] = opTypeCounts.getOrDefault("SORT MERGE JOIN", 0L);
        features[7] = opTypeCounts.getOrDefault("INDEX SCAN", 0L)
                     + opTypeCounts.getOrDefault("INDEX UNIQUE SCAN", 0L);
        features[8] = opTypeCounts.getOrDefault("INDEX RANGE SCAN", 0L);

        // Cardinality estimation error
        if (plan.getActualRows() > 0) {
            features[9] = Math.abs((double)(plan.getEstimatedRows() - plan.getActualRows())) 
                         / plan.getActualRows();
        }

        // I/O metrics per row
        long actualRows = Math.max(plan.getActualRows(), 1);
        features[10] = plan.getBufferGets() != null ? (double) plan.getBufferGets() / actualRows : 0;
        features[11] = plan.getDiskReads() != null ? (double) plan.getDiskReads() / actualRows : 0;

        // Cost distribution
        double maxOpCost = ops.stream()
            .mapToDouble(op -> op.getCost() != null ? op.getCost() : 0.0)
            .max().orElse(0.0);
        features[12] = plan.getTotalCost() > 0 ? maxOpCost / plan.getTotalCost() : 0;
        features[13] = ops.isEmpty() ? 0 : plan.getTotalCost() / ops.size();

        // Predicate counts
        features[14] = ops.stream()
            .filter(op -> op.getFilterPredicates() != null && !op.getFilterPredicates().isEmpty())
            .count();
        features[15] = ops.stream()
            .filter(op -> op.getAccessPredicates() != null && !op.getAccessPredicates().isEmpty())
            .count();

        // Temp space usage
        features[16] = ops.stream()
            .mapToDouble(op -> op.getTempSpace() != null ? op.getTempSpace() : 0.0)
            .sum();

        // Estimated vs actual rows ratio
        features[17] = plan.getEstimatedRows() > 0 
            ? (double) plan.getActualRows() / plan.getEstimatedRows() 
            : 1.0;

        return features;
    }

    /**
     * Identify which specific operations are bottlenecks.
     */
    private List<OperationBottleneck> identifyOperationBottlenecks(ExecutionPlan plan, double[] features) {
        List<OperationBottleneck> bottlenecks = new ArrayList<>();

        for (PlanOperation op : plan.getOperations()) {
            double opScore = 0.0;
            List<String> reasons = new ArrayList<>();

            // Full table scan on large tables
            if ("TABLE ACCESS FULL".equals(op.getOperationType()) && 
                op.getCardinality() != null && op.getCardinality() > 10000) {
                opScore += 0.4;
                reasons.add("Full table scan on " + op.getObjectName() + 
                    " with " + op.getCardinality() + " estimated rows");
            }

            // High cost ratio
            if (op.getCost() != null && plan.getTotalCost() > 0 && 
                op.getCost() / plan.getTotalCost() > 0.5) {
                opScore += 0.3;
                reasons.add("Operation accounts for " + 
                    String.format("%.1f%%", (op.getCost() / plan.getTotalCost()) * 100) + " of total cost");
            }

            // Filter predicates without access predicates (missing index)
            if (op.getFilterPredicates() != null && !op.getFilterPredicates().isEmpty() &&
                (op.getAccessPredicates() == null || op.getAccessPredicates().isEmpty())) {
                opScore += 0.2;
                reasons.add("Filter predicates without corresponding access predicates - potential missing index");
            }

            // Temp space usage (sorts/hash joins spilling to disk)
            if (op.getTempSpace() != null && op.getTempSpace() > 0) {
                opScore += 0.15;
                reasons.add("Operation uses " + formatBytes(op.getTempSpace().longValue()) + " temporary space");
            }

            // Cardinality estimation error at operation level
            if (op.getCardinality() != null && op.getCardinality() > 0) {
                // Simplified: compare against plan-level error
                double error = features[9]; // cardinality_error_ratio
                if (error > 10.0) {
                    opScore += 0.25;
                    reasons.add("Severe cardinality estimation error (factor of " + 
                        String.format("%.1f", error) + "x)");
                }
            }

            if (opScore > 0.15) {
                bottlenecks.add(OperationBottleneck.builder()
                    .operationId(op.getOperationId())
                    .operationType(op.getOperationType())
                    .objectName(op.getObjectName())
                    .score(Math.min(1.0, opScore))
                    .reasons(reasons)
                    .build());
            }
        }

        bottlenecks.sort(Comparator.comparingDouble(OperationBottleneck::getScore).reversed());
        return bottlenecks;
    }

    /**
     * Get feature importance from the trained model.
     */
    private Map<String, Double> getFeatureImportance(double[] features) {
        Map<String, Double> importance = new LinkedHashMap<>();
        // Approximate feature importance based on feature values and known patterns
        double total = 0;
        double[] weights = {0.15, 0.05, 0.05, 0.20, 0.08, 0.06, 0.04, 0.03, 0.04,
                           0.12, 0.06, 0.05, 0.03, 0.02, 0.01, 0.01, 0.03, 0.08};
        
        for (int i = 0; i < FEATURE_NAMES.length; i++) {
            double score = weights[i] * (features[i] > 0 ? 1.0 : 0.0);
            importance.put(FEATURE_NAMES[i], Math.round(score * 1000.0) / 1000.0);
            total += score;
        }
        // Normalize
        for (String key : importance.keySet()) {
            if (total > 0) importance.put(key, Math.round((importance.get(key) / total) * 1000.0) / 1000.0);
        }
        return importance;
    }

    private List<String> generateBottleneckRecommendations(List<OperationBottleneck> bottlenecks, ExecutionPlan plan) {
        List<String> recommendations = new ArrayList<>();

        for (OperationBottleneck bn : bottlenecks) {
            if (bn.getOperationType().contains("TABLE ACCESS FULL")) {
                recommendations.add("Consider creating an index on " + bn.getObjectName() + 
                    " to eliminate full table scan");
            }
            if (bn.getReasons().stream().anyMatch(r -> r.contains("cardinality"))) {
                recommendations.add("Update statistics on " + bn.getObjectName() + 
                    " to improve cardinality estimation");
            }
            if (bn.getReasons().stream().anyMatch(r -> r.contains("temporary space"))) {
                recommendations.add("Consider increasing PGA_AGGREGATE_TARGET or restructuring query " +
                    "to reduce sort/hash operations");
            }
        }

        return recommendations;
    }

    /**
     * Fallback rule-based analysis when ML model is unavailable.
     */
    private BottleneckAnalysis ruleBasedAnalysis(ExecutionPlan plan) {
        double score = 0.0;
        List<OperationBottleneck> bottlenecks = new ArrayList<>();

        if (Boolean.TRUE.equals(plan.getHasFullTableScan())) score += 0.3;
        if (plan.getCardinalityEstimationError() != null && plan.getCardinalityEstimationError() > 5.0) score += 0.2;
        if (plan.getDiskReads() != null && plan.getBufferGets() != null && plan.getBufferGets() > 0) {
            double diskRatio = (double) plan.getDiskReads() / plan.getBufferGets();
            if (diskRatio > 0.1) score += 0.2;
        }

        String severity = score < 0.2 ? "none" : score < 0.4 ? "low" : 
                          score < 0.6 ? "medium" : score < 0.8 ? "high" : "critical";

        return BottleneckAnalysis.builder()
            .overallScore(Math.min(1.0, score))
            .severity(severity)
            .classDistribution(new double[]{1 - score, 0, 0, 0, score})
            .operationBottlenecks(bottlenecks)
            .featureImportance(Map.of())
            .recommendations(List.of())
            .build();
    }

    private double[] generateSyntheticSample(Random random) {
        double[] features = new double[FEATURE_NAMES.length];
        double profile = random.nextDouble();

        if (profile < 0.3) {
            // Good query - low cost, index usage
            features[0] = random.nextDouble() * 100;
            features[1] = 2 + random.nextInt(5);
            features[2] = 1 + random.nextInt(3);
            features[3] = 0;
            features[7] = 1 + random.nextInt(3);
            features[8] = random.nextInt(2);
            features[9] = random.nextDouble() * 2;
            features[10] = random.nextDouble() * 5;
            features[11] = random.nextDouble() * 0.5;
        } else if (profile < 0.6) {
            // Medium query - moderate cost
            features[0] = 100 + random.nextDouble() * 5000;
            features[1] = 5 + random.nextInt(10);
            features[2] = 3 + random.nextInt(5);
            features[3] = random.nextInt(2);
            features[4] = random.nextInt(3);
            features[5] = random.nextInt(2);
            features[9] = 2 + random.nextDouble() * 8;
            features[10] = 5 + random.nextDouble() * 50;
            features[11] = 1 + random.nextDouble() * 10;
        } else {
            // Bad query - high cost, full scans
            features[0] = 5000 + random.nextDouble() * 100000;
            features[1] = 10 + random.nextInt(20);
            features[2] = 5 + random.nextInt(10);
            features[3] = 1 + random.nextInt(5);
            features[4] = random.nextInt(5);
            features[5] = random.nextInt(3);
            features[9] = 10 + random.nextDouble() * 100;
            features[10] = 50 + random.nextDouble() * 500;
            features[11] = 10 + random.nextDouble() * 100;
            features[16] = random.nextDouble() * 1e9;
        }

        features[12] = features[0] > 0 ? (0.1 + random.nextDouble() * 0.9) : 0;
        features[13] = features[1] > 0 ? features[0] / features[1] : 0;
        features[14] = random.nextInt((int) features[1] + 1);
        features[15] = random.nextInt(Math.max(1, (int) features[1]));
        features[17] = 0.1 + random.nextDouble() * 10;

        return features;
    }

    private String classifyBottleneck(double[] features) {
        double score = 0;
        score += features[3] > 0 ? 0.25 * features[3] : 0; // full table scans
        score += features[9] > 10 ? 0.2 : features[9] > 5 ? 0.1 : 0; // cardinality error
        score += features[0] > 10000 ? 0.2 : features[0] > 1000 ? 0.1 : 0; // cost
        score += features[11] > 50 ? 0.15 : features[11] > 10 ? 0.05 : 0; // disk reads
        score += features[16] > 1e8 ? 0.2 : features[16] > 1e6 ? 0.1 : 0; // temp space

        if (score < 0.1) return "none";
        if (score < 0.25) return "low";
        if (score < 0.5) return "medium";
        if (score < 0.75) return "high";
        return "critical";
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024 * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
        return String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024));
    }

    // ========== Inner classes ==========

    @lombok.Data
    @lombok.Builder
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class BottleneckAnalysis {
        private double overallScore;
        private String severity;
        private double[] classDistribution;
        private List<OperationBottleneck> operationBottlenecks;
        private Map<String, Double> featureImportance;
        private List<String> recommendations;
    }

    @lombok.Data
    @lombok.Builder
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class OperationBottleneck {
        private Integer operationId;
        private String operationType;
        private String objectName;
        private double score;
        private List<String> reasons;
    }
}
