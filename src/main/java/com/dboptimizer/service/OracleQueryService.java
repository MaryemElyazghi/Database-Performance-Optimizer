package com.dboptimizer.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.*;
import java.util.*;

/**
 * Service for interacting with Oracle Database to capture execution plans,
 * query metrics, and database internals (V$ views, DBA_ views).
 * 
 * Uses EXPLAIN PLAN, DBMS_XPLAN, and V$SQL_PLAN for comprehensive plan capture.
 * Falls back to simulated plans in dev/H2 mode.
 */
@Service
@Slf4j
public class OracleQueryService {

    private final DataSource dataSource;
    private final ObjectMapper objectMapper;

    @Value("${app.oracle.enabled:false}")
    private boolean oracleEnabled;

    public OracleQueryService(DataSource dataSource, ObjectMapper objectMapper) {
        this.dataSource = dataSource;
        this.objectMapper = objectMapper;
    }

    /**
     * Capture execution plan for a SQL query.
     * Uses EXPLAIN PLAN FOR on Oracle, or generates simulated plan in dev mode.
     */
    public PlanCapture captureExecutionPlan(String sqlText) {
        if (oracleEnabled) {
            return captureFromOracle(sqlText);
        }
        return generateSimulatedPlan(sqlText);
    }

    /**
     * Capture real execution plan from Oracle Database.
     */
    private PlanCapture captureFromOracle(String sqlText) {
        String statementId = "OPT_" + System.currentTimeMillis();

        try (Connection conn = dataSource.getConnection()) {
            // Step 1: EXPLAIN PLAN
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("EXPLAIN PLAN SET STATEMENT_ID = '" + statementId + "' FOR " + sqlText);
            }

            // Step 2: Query PLAN_TABLE for plan operations
            List<PlanOperationCapture> operations = new ArrayList<>();
            String planQuery = """
                SELECT id, parent_id, depth, operation, options, object_owner, object_name,
                       object_type, cost, cardinality, bytes, access_predicates, filter_predicates,
                       cpu_cost, io_cost, temp_space, partition_start, partition_stop
                FROM plan_table
                WHERE statement_id = ?
                ORDER BY id
                """;

            try (PreparedStatement ps = conn.prepareStatement(planQuery)) {
                ps.setString(1, statementId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        operations.add(PlanOperationCapture.builder()
                            .operationId(rs.getInt("id"))
                            .parentId(rs.getObject("parent_id") != null ? rs.getInt("parent_id") : null)
                            .depth(rs.getInt("depth"))
                            .operationType(rs.getString("operation"))
                            .options(rs.getString("options"))
                            .objectOwner(rs.getString("object_owner"))
                            .objectName(rs.getString("object_name"))
                            .objectType(rs.getString("object_type"))
                            .cost(rs.getObject("cost") != null ? rs.getDouble("cost") : null)
                            .cardinality(rs.getObject("cardinality") != null ? rs.getLong("cardinality") : null)
                            .bytes(rs.getObject("bytes") != null ? rs.getLong("bytes") : null)
                            .accessPredicates(rs.getString("access_predicates"))
                            .filterPredicates(rs.getString("filter_predicates"))
                            .cpuCost(rs.getObject("cpu_cost") != null ? rs.getDouble("cpu_cost") : null)
                            .ioCost(rs.getObject("io_cost") != null ? rs.getDouble("io_cost") : null)
                            .tempSpace(rs.getObject("temp_space") != null ? rs.getDouble("temp_space") : null)
                            .build());
                    }
                }
            }

            // Step 3: Get DBMS_XPLAN formatted output
            String xplanJson = "";
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery(
                     "SELECT * FROM TABLE(DBMS_XPLAN.DISPLAY('PLAN_TABLE', '" + statementId + "', 'ALL'))")) {
                StringBuilder sb = new StringBuilder();
                while (rs.next()) {
                    sb.append(rs.getString(1)).append("\n");
                }
                xplanJson = sb.toString();
            }

            // Step 4: Cleanup plan table
            try (Statement stmt = conn.createStatement()) {
                stmt.execute("DELETE FROM plan_table WHERE statement_id = '" + statementId + "'");
            }

            // Step 5: Get runtime statistics from V$SQL if available
            Double elapsedTime = 0.0, cpuTime = 0.0;
            Long bufferGets = 0L, diskReads = 0L, actualRows = 0L;

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT elapsed_time/1000 as elapsed_ms, cpu_time/1000 as cpu_ms, " +
                    "buffer_gets, disk_reads, rows_processed FROM v$sql WHERE sql_text LIKE ? AND ROWNUM = 1")) {
                ps.setString(1, sqlText.substring(0, Math.min(50, sqlText.length())) + "%");
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        elapsedTime = rs.getDouble("elapsed_ms");
                        cpuTime = rs.getDouble("cpu_ms");
                        bufferGets = rs.getLong("buffer_gets");
                        diskReads = rs.getLong("disk_reads");
                        actualRows = rs.getLong("rows_processed");
                    }
                }
            } catch (SQLException e) {
                log.debug("V$SQL not accessible (insufficient privileges): {}", e.getMessage());
            }

            double totalCost = operations.stream()
                .filter(op -> op.getDepth() == 0)
                .mapToDouble(op -> op.getCost() != null ? op.getCost() : 0)
                .sum();

            long estimatedRows = operations.stream()
                .filter(op -> op.getDepth() == 0)
                .mapToLong(op -> op.getCardinality() != null ? op.getCardinality() : 0)
                .sum();

            int maxDepth = operations.stream().mapToInt(PlanOperationCapture::getDepth).max().orElse(0);

            double cardError = actualRows > 0 && estimatedRows > 0 
                ? Math.abs((double)(estimatedRows - actualRows)) / actualRows 
                : 0.0;

            return PlanCapture.builder()
                .planJson(xplanJson)
                .totalCost(totalCost)
                .estimatedRows(estimatedRows)
                .actualRows(actualRows)
                .elapsedTimeMs(elapsedTime)
                .cpuTimeMs(cpuTime)
                .bufferGets(bufferGets)
                .diskReads(diskReads)
                .planDepth(maxDepth)
                .cardinalityError(cardError)
                .hasFullTableScan(operations.stream().anyMatch(op -> "TABLE ACCESS".equals(op.getOperationType()) && "FULL".equals(op.getOptions())))
                .hasNestedLoop(operations.stream().anyMatch(op -> "NESTED LOOPS".equals(op.getOperationType())))
                .hasHashJoin(operations.stream().anyMatch(op -> "HASH JOIN".equals(op.getOperationType())))
                .hasSortMergeJoin(operations.stream().anyMatch(op -> "SORT".equals(op.getOperationType()) && "JOIN".equals(op.getOptions())))
                .hasIndexScan(operations.stream().anyMatch(op -> op.getOperationType() != null && op.getOperationType().contains("INDEX")))
                .hasIndexRangeScan(operations.stream().anyMatch(op -> "INDEX".equals(op.getOperationType()) && "RANGE SCAN".equals(op.getOptions())))
                .operations(operations)
                .build();

        } catch (SQLException e) {
            log.error("Failed to capture execution plan from Oracle", e);
            return generateSimulatedPlan(sqlText);
        }
    }

    /**
     * Generate a realistic simulated execution plan for dev/testing without Oracle.
     * Analyzes SQL structure to create representative plan operations.
     */
    private PlanCapture generateSimulatedPlan(String sqlText) {
        Random random = new Random(sqlText.hashCode());
        String upperSql = sqlText.toUpperCase().trim();
        List<PlanOperationCapture> operations = new ArrayList<>();

        boolean hasWhere = upperSql.contains("WHERE");
        boolean hasJoin = upperSql.contains("JOIN");
        boolean hasOrderBy = upperSql.contains("ORDER BY");
        boolean hasGroupBy = upperSql.contains("GROUP BY");
        boolean hasSubquery = upperSql.contains("SELECT") && upperSql.indexOf("SELECT", 7) > 0;

        int opId = 0;
        String[] tables = extractTableNames(upperSql);

        // Root: SELECT STATEMENT
        operations.add(PlanOperationCapture.builder()
            .operationId(opId)
            .parentId(null)
            .depth(0)
            .operationType("SELECT STATEMENT")
            .cost(100.0 + random.nextDouble() * 50000)
            .cardinality((long)(100 + random.nextInt(1000000)))
            .build());

        int rootId = opId++;

        // Add SORT if ORDER BY
        int currentParent = rootId;
        if (hasOrderBy) {
            operations.add(PlanOperationCapture.builder()
                .operationId(opId)
                .parentId(currentParent)
                .depth(1)
                .operationType("SORT")
                .options("ORDER BY")
                .cost(200.0 + random.nextDouble() * 5000)
                .cardinality(operations.get(0).getCardinality())
                .tempSpace(random.nextDouble() > 0.5 ? (double)(random.nextInt(100) * 1024 * 1024) : null)
                .build());
            currentParent = opId++;
        }

        // Add HASH GROUP BY if GROUP BY
        if (hasGroupBy) {
            operations.add(PlanOperationCapture.builder()
                .operationId(opId)
                .parentId(currentParent)
                .depth(hasOrderBy ? 2 : 1)
                .operationType("HASH")
                .options("GROUP BY")
                .cost(150.0 + random.nextDouble() * 3000)
                .cardinality((long)(10 + random.nextInt(10000)))
                .build());
            currentParent = opId++;
        }

        if (hasJoin && tables.length >= 2) {
            // JOIN operation
            String joinType = random.nextDouble() > 0.5 ? "HASH JOIN" : "NESTED LOOPS";
            int joinDepth = operations.size();

            operations.add(PlanOperationCapture.builder()
                .operationId(opId)
                .parentId(currentParent)
                .depth(joinDepth)
                .operationType(joinType)
                .cost(500.0 + random.nextDouble() * 20000)
                .cardinality((long)(100 + random.nextInt(500000)))
                .accessPredicates(tables.length >= 2 ? 
                    "\"" + tables[0] + "\".\"ID\" = \"" + tables[1] + "\".\"" + tables[0] + "_ID\"" : null)
                .build());
            int joinId = opId++;

            // Outer table access
            boolean outerIndexed = hasWhere && random.nextDouble() > 0.3;
            operations.add(PlanOperationCapture.builder()
                .operationId(opId)
                .parentId(joinId)
                .depth(joinDepth + 1)
                .operationType(outerIndexed ? "INDEX" : "TABLE ACCESS")
                .options(outerIndexed ? "RANGE SCAN" : "FULL")
                .objectOwner("APP_SCHEMA")
                .objectName(tables[0])
                .objectType("TABLE")
                .cost(outerIndexed ? 5.0 + random.nextDouble() * 100 : 500.0 + random.nextDouble() * 10000)
                .cardinality((long)(outerIndexed ? 10 + random.nextInt(1000) : 10000 + random.nextInt(500000)))
                .filterPredicates(hasWhere ? "\"" + tables[0] + "\".\"STATUS\" = 'ACTIVE'" : null)
                .build());
            opId++;

            // Inner table access
            boolean innerIndexed = random.nextDouble() > 0.4;
            operations.add(PlanOperationCapture.builder()
                .operationId(opId)
                .parentId(joinId)
                .depth(joinDepth + 1)
                .operationType(innerIndexed ? "INDEX" : "TABLE ACCESS")
                .options(innerIndexed ? "UNIQUE SCAN" : "FULL")
                .objectOwner("APP_SCHEMA")
                .objectName(tables.length > 1 ? tables[1] : "TABLE_B")
                .objectType("TABLE")
                .cost(innerIndexed ? 2.0 + random.nextDouble() * 50 : 300.0 + random.nextDouble() * 8000)
                .cardinality((long)(innerIndexed ? 1 + random.nextInt(100) : 5000 + random.nextInt(200000)))
                .filterPredicates(hasWhere && tables.length > 1 ? 
                    "\"" + tables[1] + "\".\"CREATED_DATE\" > SYSDATE - 30" : null)
                .build());
            opId++;
        } else {
            // Single table access
            boolean indexed = hasWhere && random.nextDouble() > 0.4;
            int depth = operations.size();
            
            operations.add(PlanOperationCapture.builder()
                .operationId(opId)
                .parentId(currentParent)
                .depth(depth)
                .operationType(indexed ? "INDEX" : "TABLE ACCESS")
                .options(indexed ? "RANGE SCAN" : "FULL")
                .objectOwner("APP_SCHEMA")
                .objectName(tables.length > 0 ? tables[0] : "MAIN_TABLE")
                .objectType("TABLE")
                .cost(indexed ? 10.0 + random.nextDouble() * 200 : 1000.0 + random.nextDouble() * 30000)
                .cardinality((long)(indexed ? 50 + random.nextInt(5000) : 50000 + random.nextInt(1000000)))
                .filterPredicates(hasWhere ? "\"MAIN_TABLE\".\"CATEGORY\" = 'ELECTRONICS'" : null)
                .accessPredicates(indexed ? "\"MAIN_TABLE\".\"ID\" BETWEEN 1000 AND 2000" : null)
                .build());
            opId++;
        }

        // Calculate totals
        double totalCost = operations.stream()
            .filter(op -> op.getDepth() == 0)
            .mapToDouble(op -> op.getCost() != null ? op.getCost() : 0)
            .sum();

        long estimatedRows = operations.get(0).getCardinality() != null ? operations.get(0).getCardinality() : 1000;
        long actualRows = (long)(estimatedRows * (0.3 + random.nextDouble() * 3));

        int maxDepth = operations.stream().mapToInt(PlanOperationCapture::getDepth).max().orElse(0);
        double elapsedMs = totalCost * (0.01 + random.nextDouble() * 0.1);

        return PlanCapture.builder()
            .planJson(generateXPlanOutput(operations))
            .totalCost(totalCost)
            .estimatedRows(estimatedRows)
            .actualRows(actualRows)
            .elapsedTimeMs(Math.round(elapsedMs * 100.0) / 100.0)
            .cpuTimeMs(Math.round(elapsedMs * 0.7 * 100.0) / 100.0)
            .bufferGets((long)(totalCost * 10 * random.nextDouble()))
            .diskReads((long)(totalCost * 2 * random.nextDouble()))
            .planDepth(maxDepth)
            .cardinalityError(actualRows > 0 ? Math.abs((double)(estimatedRows - actualRows)) / actualRows : 0)
            .hasFullTableScan(operations.stream().anyMatch(op -> "TABLE ACCESS".equals(op.getOperationType()) && "FULL".equals(op.getOptions())))
            .hasNestedLoop(operations.stream().anyMatch(op -> "NESTED LOOPS".equals(op.getOperationType())))
            .hasHashJoin(operations.stream().anyMatch(op -> "HASH JOIN".equals(op.getOperationType())))
            .hasSortMergeJoin(false)
            .hasIndexScan(operations.stream().anyMatch(op -> "INDEX".equals(op.getOperationType())))
            .hasIndexRangeScan(operations.stream().anyMatch(op -> "INDEX".equals(op.getOperationType()) && "RANGE SCAN".equals(op.getOptions())))
            .operations(operations)
            .build();
    }

    private String[] extractTableNames(String sql) {
        List<String> tables = new ArrayList<>();
        String upper = sql.toUpperCase();
        
        // Simple extraction from FROM and JOIN clauses
        String[] fromParts = upper.split("\\bFROM\\b|\\bJOIN\\b");
        for (int i = 1; i < fromParts.length; i++) {
            String part = fromParts[i].trim().split("\\s+|,|\\bWHERE\\b|\\bON\\b|\\bGROUP\\b|\\bORDER\\b")[0];
            if (!part.isEmpty() && !part.startsWith("(")) {
                tables.add(part);
            }
        }

        return tables.isEmpty() ? new String[]{"MAIN_TABLE"} : tables.toArray(new String[0]);
    }

    private String generateXPlanOutput(List<PlanOperationCapture> operations) {
        StringBuilder sb = new StringBuilder();
        sb.append("Plan hash value: ").append(Math.abs(operations.hashCode())).append("\n\n");
        sb.append(String.format("%-4s | %-4s | %-30s | %-15s | %10s | %10s%n", 
            "Id", "Pid", "Operation", "Name", "Cost", "Rows"));
        sb.append("-".repeat(90)).append("\n");

        for (PlanOperationCapture op : operations) {
            String indent = "  ".repeat(op.getDepth());
            String opName = op.getOperationType() + (op.getOptions() != null ? " " + op.getOptions() : "");
            sb.append(String.format("%-4d | %-4s | %-30s | %-15s | %10s | %10s%n",
                op.getOperationId(),
                op.getParentId() != null ? String.valueOf(op.getParentId()) : "",
                indent + opName,
                op.getObjectName() != null ? op.getObjectName() : "",
                op.getCost() != null ? String.format("%.0f", op.getCost()) : "",
                op.getCardinality() != null ? String.valueOf(op.getCardinality()) : ""));
        }

        return sb.toString();
    }

    // ========== Value Objects ==========

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PlanCapture {
        private String planJson;
        private double totalCost;
        private long estimatedRows;
        private long actualRows;
        private double elapsedTimeMs;
        private double cpuTimeMs;
        private long bufferGets;
        private long diskReads;
        private int planDepth;
        private double cardinalityError;
        private boolean hasFullTableScan;
        private boolean hasNestedLoop;
        private boolean hasHashJoin;
        private boolean hasSortMergeJoin;
        private boolean hasIndexScan;
        private boolean hasIndexRangeScan;
        private List<PlanOperationCapture> operations;
    }

    @Data @Builder @NoArgsConstructor @AllArgsConstructor
    public static class PlanOperationCapture {
        private int operationId;
        private Integer parentId;
        private int depth;
        private String operationType;
        private String options;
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
    }
}
