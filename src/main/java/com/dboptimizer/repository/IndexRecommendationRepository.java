package com.dboptimizer.repository;

import com.dboptimizer.model.IndexRecommendation;
import com.dboptimizer.model.IndexRecommendation.RecommendationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface IndexRecommendationRepository extends JpaRepository<IndexRecommendation, Long> {

    List<IndexRecommendation> findByStatus(RecommendationStatus status);

    List<IndexRecommendation> findByTableNameOrderByConfidenceScoreDesc(String tableName);

    @Query("SELECT ir FROM IndexRecommendation ir WHERE ir.confidenceScore >= :threshold ORDER BY ir.confidenceScore DESC")
    List<IndexRecommendation> findHighConfidenceRecommendations(@Param("threshold") Double threshold);

    @Query("SELECT AVG(ir.confidenceScore) FROM IndexRecommendation ir WHERE ir.status = 'SUGGESTED'")
    Double getAvgConfidenceScore();

    @Query("SELECT AVG(ir.actualImprovementPct) FROM IndexRecommendation ir WHERE ir.status = 'APPLIED' AND ir.actualImprovementPct IS NOT NULL")
    Double getAvgActualImprovement();

    @Query("SELECT COUNT(ir) FROM IndexRecommendation ir WHERE ir.status = 'APPLIED'")
    Long countAppliedRecommendations();

    @Query("SELECT ir FROM IndexRecommendation ir WHERE ir.tableName = :tableName AND ir.indexColumns = :columns")
    List<IndexRecommendation> findDuplicateRecommendations(
        @Param("tableName") String tableName,
        @Param("columns") String columns
    );
}
