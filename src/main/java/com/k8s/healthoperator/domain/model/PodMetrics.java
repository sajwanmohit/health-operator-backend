package com.k8s.healthoperator.domain.model;

import java.time.Instant;

public record PodMetrics(
    double cpuUsagePercent,
    double memoryUsagePercent,
    long restartCount,
    boolean readinessProbePassing,
    boolean livenessProbePassing,
    long errorLogCount,
    double responseLatencyMs,
    double requestSuccessRate,
    long networkBytesReceived,
    long networkBytesSent,
    long fileSystemUsageBytes,
    Instant collectedAt
) {
    public boolean isOOMKilled() {
        return false;
    }

    public boolean isCrashLoopBackOff() {
        return restartCount > 5;
    }

    public boolean isResourceConstrained() {
        return cpuUsagePercent > 90 || memoryUsagePercent > 90;
    }
}
