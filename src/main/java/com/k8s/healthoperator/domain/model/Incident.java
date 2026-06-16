package com.k8s.healthoperator.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record Incident(
    UUID id,
    String title,
    String description,
    String podName,
    String namespace,
    String clusterId,
    String workloadName,
    IncidentSeverity severity,
    IncidentStatus status,
    List<String> affectedContainers,
    String rootCause,
    String resolution,
    Instant detectedAt,
    Instant resolvedAt,
    Instant createdAt,
    Instant updatedAt
) {
    public enum IncidentSeverity {
        CRITICAL,
        HIGH,
        MEDIUM,
        LOW,
        INFO
    }

    public enum IncidentStatus {
        DETECTED,
        INVESTIGATING,
        MITIGATING,
        RESOLVED,
        CLOSED
    }
}
