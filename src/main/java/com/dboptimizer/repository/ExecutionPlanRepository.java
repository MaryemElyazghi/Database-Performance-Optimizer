package com.dboptimizer.repository;

import com.dboptimizer.model.*;
import com.dboptimizer.model.ExecutionPlan.AnalysisStatus;
import com.dboptimizer.model.IndexRecommendation.RecommendationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ExecutionPlanRepository extends JpaRepository<ExecutionPlan, Long> {

    Optional<ExecutionPlan> findBySqlHash(String sqlHash);

    List<ExecutionPlan> findByAnalysisStatus(AnalysisStatus status);

    @Query("SELECT ep FROM ExecutionPlan ep WHERE ep.capturedAt >= :since ORDER BY ep.elapsedTimeMs DESC")
    List<ExecutionPlan> findSlowestQueries(@Param("since") LocalDateTime since, Pageable pageable);

    @Query("SELECT ep FROM ExecutionPlan ep WHERE ep.bottleneckScore >= :threshold ORDER BY ep.bottleneckScore DESC")
    List<ExecutionPlan> findHighBottleneckPlans(@Param("threshold") Double threshold, Pageable pageable);

    @Query("SELECT ep FROM ExecutionPlan ep WHERE ep.hasFullTableScan = true AND ep.capturedAt >= :since")
    List<ExecutionPlan> findFullTableScans(@Param("since") LocalDateTime since);

    @Query("SELECT COUNT(ep) FROM ExecutionPlan ep WHERE ep.analysisStatus = 'COMPLETED'")
    Long countAnalyzedPlans();

    @Query("SELECT AVG(ep.elapsedTimeMs) FROM ExecutionPlan ep WHERE ep.capturedAt >= :since")
    Double getAvgElapsedTime(@Param("since") LocalDateTime since);

    Page<ExecutionPlan> findByWorkloadType(ExecutionPlan.WorkloadType workloadType, Pageable pageable);
}
