package com.k8s.healthoperator.domain.model;

import java.time.Instant;
import java.util.UUID;

public record ScalingDecision(
    UUID id,
    String workloadName,
    String namespace,
    String clusterId,
    String workloadKind,
    ScalingAction action,
    int currentReplicas,
    int targetReplicas,
    String reason,
    double healthScoreBefore,
    Double healthScoreAfter,
    ScalingTrigger trigger,
    Instant decidedAt,
    Instant executedAt,
    ScalingStatus status
) {
    public enum ScalingAction {
        SCALE_UP,
        SCALE_DOWN,
        RESTART,
        QUARANTINE,
        REPLACE,
        EVICT
    }

    public enum ScalingTrigger {
        CPU_THRESHOLD,
        MEMORY_THRESHOLD,
        HEALTH_SCORE,
        PREDICTIVE,
        RESPONSE_TIME,
        QUEUE_BACKLOG,
        MANUAL,
        NODE_FAILURE,
        CRASH_LOOP
    }

    public enum ScalingStatus {
        PENDING,
        APPROVED,
        EXECUTING,
        COMPLETED,
        FAILED,
        REJECTED,
        COOLDOWN
    }
}
