package com.dboptimizer.service;

import com.dboptimizer.dto.ApiDtos.*;
import com.dboptimizer.model.BufferPoolStats;
import com.dboptimizer.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service providing aggregated dashboard statistics and monitoring data.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardService {

    private final ExecutionPlanRepository planRepository;
    private final IndexRecommendationRepository recommendationRepository;
    private final QueryMetricsRepository queryMetricsRepository;
    private final BufferPoolStatsRepository bufferPoolStatsRepository;

    @Cacheable(value = "dashboardStats", key = "'current'")
    public DashboardStats getDashboardStats() {
        LocalDateTime last24h = LocalDateTime.now().minusHours(24);
        LocalDateTime last7d = LocalDateTime.now().minusDays(7);

        // Query counts
        Long totalAnalyzed = planRepository.countAnalyzedPlans();
        Long totalRecommendations = recommendationRepository.count();
        Long appliedRecommendations = recommendationRepository.countAppliedRecommendations();
        Double avgImprovement = recommendationRepository.getAvgActualImprovement();
        Double avgConfidence = recommendationRepository.getAvgConfidenceScore();

        // Slowest queries
        List<TopQueryInfo> slowest = planRepository.findSlowestQueries(last7d, PageRequest.of(0, 10))
            .stream()
            .map(ep -> TopQueryInfo.builder()
                .sqlHash(ep.getSqlHash())
                .sqlTextPreview(ep.getSqlText().length() > 80 ? ep.getSqlText().substring(0, 80) + "..." : ep.getSqlText())
                .elapsedTimeMs(ep.getElapsedTimeMs())
                .build())
            .collect(Collectors.toList());

        // Buffer pool info
        BufferPoolInfo bpInfo = bufferPoolStatsRepository.findLatestSnapshot()
            .map(bps -> BufferPoolInfo.builder()
                .hitRatio(bps.getHitRatio())
                .totalSize(bps.getBufferPoolSize())
                .freeBuffers(bps.getFreeBuffers())
                .healthStatus(bps.getHitRatio() != null && bps.getHitRatio() > 95 ? "HEALTHY" :
                    bps.getHitRatio() != null && bps.getHitRatio() > 85 ? "WARNING" : "CRITICAL")
                .build())
            .orElse(BufferPoolInfo.builder().healthStatus("UNKNOWN").build());

        return DashboardStats.builder()
            .totalQueriesAnalyzed(totalAnalyzed != null ? totalAnalyzed : 0)
            .totalRecommendations(totalRecommendations != null ? totalRecommendations : 0)
            .appliedRecommendations(appliedRecommendations != null ? appliedRecommendations : 0)
            .avgImprovementPct(avgImprovement != null ? avgImprovement : 0.0)
            .avgConfidenceScore(avgConfidence != null ? avgConfidence : 0.0)
            .slowestQueries(slowest)
            .bufferPoolInfo(bpInfo)
            .build();
    }
}
