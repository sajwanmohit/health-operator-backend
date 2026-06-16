package com.k8s.healthoperator.domain.policy;

import com.k8s.healthoperator.domain.model.HealthScore;
import com.k8s.healthoperator.domain.model.PodMetrics;
import com.k8s.healthoperator.domain.model.PodStatus;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class HealthIntelligenceEngine {

    private static final double CPU_WEIGHT = 0.20;
    private static final double MEMORY_WEIGHT = 0.20;
    private static final double RESTART_WEIGHT = 0.20;
    private static final double PROBE_WEIGHT = 0.20;
    private static final double ERROR_RATE_WEIGHT = 0.10;
    private static final double LATENCY_WEIGHT = 0.10;
    private static final double LATENCY_THRESHOLD_MS = 500.0;
    private static final double ERROR_RATE_THRESHOLD = 0.05;
    private static final long MAX_RESTART_COUNT = 10;

    public HealthScore calculateHealthScore(PodMetrics metrics, PodStatus status) {
        double cpuScore = calculateCpuScore(metrics.cpuUsagePercent());
        double memoryScore = calculateMemoryScore(metrics.memoryUsagePercent());
        double restartScore = calculateRestartScore(metrics.restartCount());
        double probeScore = calculateProbeScore(metrics, status);
        double errorRateScore = calculateErrorRateScore(metrics.errorLogCount(), metrics.requestSuccessRate());
        double latencyScore = calculateLatencyScore(metrics.responseLatencyMs());
        double nodeHealthScore = calculateNodeHealthScore(metrics);

        return HealthScore.builder()
            .cpuScore(cpuScore)
            .memoryScore(memoryScore)
            .restartScore(restartScore)
            .probeScore(probeScore)
            .errorRateScore(errorRateScore)
            .latencyScore(latencyScore)
            .nodeHealthScore(nodeHealthScore)
            .build();
    }

    double calculateCpuScore(double cpuPercent) {
        if (cpuPercent <= 0) return 100;
        if (cpuPercent >= 100) return 0;
        return Math.max(0, 100 - (cpuPercent * 1.0));
    }

    double calculateMemoryScore(double memoryPercent) {
        if (memoryPercent <= 0) return 100;
        if (memoryPercent >= 100) return 0;
        return Math.max(0, 100 - (memoryPercent * 1.0));
    }

    double calculateRestartScore(long restartCount) {
        if (restartCount <= 0) return 100;
        if (restartCount >= MAX_RESTART_COUNT) return 0;
        return Math.max(0, 100 - (restartCount * 10.0));
    }

    double calculateProbeScore(PodMetrics metrics, PodStatus status) {
        double score = 100;
        if (!metrics.readinessProbePassing()) score -= 40;
        if (!metrics.livenessProbePassing()) score -= 40;
        if (status == PodStatus.CRASH_LOOP_BACK_OFF) score -= 30;
        if (status == PodStatus.OOM_KILLED) score -= 50;
        if (status == PodStatus.NODE_LOST) score -= 60;
        return Math.max(0, score);
    }

    double calculateErrorRateScore(long errorCount, double successRate) {
        if (successRate >= 0.999) return 100;
        if (errorCount <= 0) return 100;
        double errorRate = 1.0 - successRate;
        if (errorRate >= ERROR_RATE_THRESHOLD) return 0;
        return Math.max(0, 100 - (errorRate / ERROR_RATE_THRESHOLD * 100));
    }

    double calculateLatencyScore(double latencyMs) {
        if (latencyMs <= 0) return 100;
        if (latencyMs >= LATENCY_THRESHOLD_MS * 4) return 0;
        if (latencyMs >= LATENCY_THRESHOLD_MS) {
            return Math.max(0, 100 - ((latencyMs - LATENCY_THRESHOLD_MS) / (LATENCY_THRESHOLD_MS * 3) * 100));
        }
        return 100;
    }

    double calculateNodeHealthScore(PodMetrics metrics) {
        double score = 100;
        if (metrics.cpuUsagePercent() > 90) score -= 20;
        if (metrics.memoryUsagePercent() > 90) score -= 20;
        if (metrics.fileSystemUsageBytes() > 90) score -= 10;
        return Math.max(0, score);
    }
}
