package com.dboptimizer.repository;

import com.dboptimizer.model.BufferPoolStats;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface BufferPoolStatsRepository extends JpaRepository<BufferPoolStats, Long> {

    @Query("SELECT bps FROM BufferPoolStats bps ORDER BY bps.snapshotAt DESC LIMIT 1")
    Optional<BufferPoolStats> findLatestSnapshot();
}
