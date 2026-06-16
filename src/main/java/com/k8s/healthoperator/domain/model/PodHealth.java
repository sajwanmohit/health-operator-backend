package com.k8s.healthoperator.domain.model;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record PodHealth(
    UUID id,
    String podName,
    String namespace,
    String clusterId,
    String workloadName,
    String workloadKind,
    String nodeName,
    HealthScore score,
    PodMetrics metrics,
    PodStatus status,
    Map<String, String> labels,
    Map<String, String> annotations,
    Instant observedAt,
    Instant createdAt,
    Instant updatedAt
) {
    public boolean isHealthy() {
        return score.value() >= 60;
    }

    public boolean isCritical() {
        return score.value() < 30;
    }

    public boolean requiresScaling() {
        return score.value() < 60 || metrics.cpuUsagePercent() > 75 || metrics.memoryUsagePercent() > 80;
    }
}
