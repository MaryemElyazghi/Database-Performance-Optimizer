package com.dboptimizer.repository;

import com.dboptimizer.model.QueryMetrics;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface QueryMetricsRepository extends JpaRepository<QueryMetrics, Long> {

    List<QueryMetrics> findBySqlHashOrderByCollectedAtDesc(String sqlHash);

    @Query("SELECT qm FROM QueryMetrics qm WHERE qm.collectedAt >= :since ORDER BY qm.avgElapsedTimeMs DESC")
    List<QueryMetrics> findSlowQueriesSince(@Param("since") LocalDateTime since);

    @Query("SELECT qm FROM QueryMetrics qm WHERE qm.bufferCacheHitRatio < :threshold")
    List<QueryMetrics> findLowCacheHitQueries(@Param("threshold") Double threshold);
}
