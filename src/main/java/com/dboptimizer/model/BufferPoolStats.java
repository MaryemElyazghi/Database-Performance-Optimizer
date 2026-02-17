package com.dboptimizer.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

/**
 * Buffer pool statistics snapshot from Oracle SGA.
 * Critical for understanding I/O patterns and cache efficiency.
 */
@Entity
@Table(name = "buffer_pool_stats")
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
public class BufferPoolStats {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String poolName;

    private Long bufferPoolSize;

    private Long freeBuffers;

    private Long dirtyBuffers;

    private Long pinnedBuffers;

    private Double hitRatio;

    private Long physicalReads;

    private Long physicalWrites;

    private Long dbBlockGets;

    private Long consistentGets;

    private Long freeBufferWaits;

    private Long bufferBusyWaits;

    @Column(nullable = false)
    private LocalDateTime snapshotAt;

    @PrePersist
    protected void onCreate() {
        if (snapshotAt == null) snapshotAt = LocalDateTime.now();
    }
}
