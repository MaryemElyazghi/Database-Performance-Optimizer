package com.dboptimizer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Database Performance Optimizer - PFE 2026
 * 
 * ML-powered system analyzing SQL execution plans to identify bottlenecks
 * and recommend indexing strategies for Oracle Database.
 * 
 * Features:
 * - SQL Execution Plan Analysis
 * - ML-based Bottleneck Detection (Random Forest, Gradient Boosting)
 * - Automated Index Recommendation Engine
 * - Cost-Based Optimization for OLTP/OLAP workloads
 * - Real-time Query Performance Monitoring
 * - Buffer Pool & Cardinality Estimation Analysis
 */
@SpringBootApplication
@EnableCaching
@EnableAsync
@EnableScheduling
public class DbPerformanceOptimizerApplication {

    public static void main(String[] args) {
        SpringApplication.run(DbPerformanceOptimizerApplication.class, args);
    }
}
