package com.k8s.healthoperator.domain.policy;

import com.k8s.healthoperator.domain.model.*;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Component
@Slf4j
public class ScalingDecisionEngine {

    private static final int COOLDOWN_SECONDS = 120;
    private static final int MAX_SCALE_UP_RATE_PER_MINUTE = 10;
    private static final int MIN_REPLICAS = 1;
    private static final int MAX_REPLICAS = 100;
    private static final double CPU_SCALE_UP_THRESHOLD = 75.0;
    private static final double MEMORY_SCALE_UP_THRESHOLD = 80.0;
    private static final double CPU_SCALE_DOWN_THRESHOLD = 30.0;
    private static final double MEMORY_SCALE_DOWN_THRESHOLD = 40.0;
    private static final double HEALTH_SCORE_SCALE_UP_THRESHOLD = 60.0;
    private static final double HEALTH_SCORE_SCALE_DOWN_THRESHOLD = 90.0;
    private static final int PREDICTIVE_SCALE_AHEAD_MINUTES = 5;

    private final Map<String, Instant> cooldownTracker = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> rateLimitCounter = new ConcurrentHashMap<>();
    private CircuitBreaker circuitBreaker;

    @PostConstruct
    void init() {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(30))
            .slidingWindowSize(10)
            .build();
        this.circuitBreaker = CircuitBreakerRegistry.of(config)
            .circuitBreaker("scalingDecision");
    }

    public Optional<ScalingDecision> evaluate(HealthScore healthScore, PodMetrics metrics,
                                               WorkloadInfo workload, List<HealthScore> recentScores) {
        if (isInCooldown(workload)) {
            log.debug("Workload {} is in cooldown period", workload.name());
            return Optional.empty();
        }

        if (!rateLimitExceeded(workload)) {
            log.warn("Rate limit exceeded for workload {}", workload.name());
            return Optional.empty();
        }

        ScalingDecision decision = circuitBreaker.executeSupplier(() -> makeDecision(healthScore, metrics, workload, recentScores));
        if (decision != null) {
            startCooldown(workload);
            return Optional.of(decision);
        }
        return Optional.empty();
    }

    private ScalingDecision makeDecision(HealthScore healthScore, PodMetrics metrics,
                                          WorkloadInfo workload, List<HealthScore> recentScores) {
        int currentReplicas = workload.currentReplicas();

        if (shouldScaleUp(healthScore, metrics, recentScores)) {
            int targetReplicas = calculateScaleUpTarget(currentReplicas, healthScore);
            targetReplicas = clampReplicas(targetReplicas);
            if (targetReplicas > currentReplicas && safetyCheckPassed(workload, targetReplicas)) {
                return createDecision(workload, currentReplicas, targetReplicas,
                    ScalingDecision.ScalingAction.SCALE_UP,
                    ScalingDecision.ScalingTrigger.HEALTH_SCORE,
                    buildScaleUpReason(healthScore, metrics));
            }
        }

        if (shouldScaleDown(healthScore, metrics, recentScores)) {
            int targetReplicas = calculateScaleDownTarget(currentReplicas, healthScore);
            targetReplicas = clampReplicas(targetReplicas);
            if (targetReplicas < currentReplicas && targetReplicas >= MIN_REPLICAS && safetyCheckPassed(workload, targetReplicas)) {
                return createDecision(workload, currentReplicas, targetReplicas,
                    ScalingDecision.ScalingAction.SCALE_DOWN,
                    ScalingDecision.ScalingTrigger.HEALTH_SCORE,
                    buildScaleDownReason(healthScore, metrics));
            }
        }

        if (healthScore.value() < 30) {
            int targetReplicas = Math.min(currentReplicas + 2, MAX_REPLICAS);
            return createDecision(workload, currentReplicas, targetReplicas,
                ScalingDecision.ScalingAction.SCALE_UP,
                ScalingDecision.ScalingTrigger.HEALTH_SCORE,
                "Critical health score: " + healthScore.value());
        }

        return null;
    }

    private boolean shouldScaleUp(HealthScore healthScore, PodMetrics metrics, List<HealthScore> recentScores) {
        if (healthScore.value() < HEALTH_SCORE_SCALE_UP_THRESHOLD) return true;
        if (metrics.cpuUsagePercent() > CPU_SCALE_UP_THRESHOLD) return true;
        if (metrics.memoryUsagePercent() > MEMORY_SCALE_UP_THRESHOLD) return true;
        if (metrics.responseLatencyMs() > 1000) return true;
        return isTrendingDown(recentScores);
    }

    private boolean shouldScaleDown(HealthScore healthScore, PodMetrics metrics, List<HealthScore> recentScores) {
        if (healthScore.value() < HEALTH_SCORE_SCALE_DOWN_THRESHOLD) return false;
        if (metrics.cpuUsagePercent() > CPU_SCALE_DOWN_THRESHOLD) return false;
        if (metrics.memoryUsagePercent() > MEMORY_SCALE_DOWN_THRESHOLD) return false;
        return isTrendingUp(recentScores) && recentScores.size() >= 5;
    }

    private boolean isTrendingDown(List<HealthScore> recentScores) {
        if (recentScores.size() < 3) return false;
        int n = recentScores.size();
        return recentScores.get(n - 1).value() < recentScores.get(n - 3).value();
    }

    private boolean isTrendingUp(List<HealthScore> recentScores) {
        if (recentScores.size() < 3) return false;
        int n = recentScores.size();
        return recentScores.get(n - 1).value() > recentScores.get(n - 3).value();
    }

    private int calculateScaleUpTarget(int current, HealthScore healthScore) {
        double deficit = 100 - healthScore.value();
        double factor = 1.0 + (deficit / 100.0) * 2.0;
        return (int) Math.ceil(current * Math.min(factor, 3.0));
    }

    private int calculateScaleDownTarget(int current, HealthScore healthScore) {
        double surplus = healthScore.value() - 50;
        double factor = 1.0 - (surplus / 100.0) * 0.5;
        return Math.max(MIN_REPLICAS, (int) Math.floor(current * Math.max(factor, 0.5)));
    }

    private int clampReplicas(int replicas) {
        return Math.max(MIN_REPLICAS, Math.min(MAX_REPLICAS, replicas));
    }

    private boolean safetyCheckPassed(WorkloadInfo workload, int targetReplicas) {
        return targetReplicas >= MIN_REPLICAS && targetReplicas <= MAX_REPLICAS;
    }

    private boolean isInCooldown(WorkloadInfo workload) {
        Instant cooldownStart = cooldownTracker.get(workloadKey(workload));
        return cooldownStart != null && Instant.now().isBefore(cooldownStart.plusSeconds(COOLDOWN_SECONDS));
    }

    private void startCooldown(WorkloadInfo workload) {
        cooldownTracker.put(workloadKey(workload), Instant.now());
    }

    private boolean rateLimitExceeded(WorkloadInfo workload) {
        String key = workloadKey(workload);
        AtomicInteger counter = rateLimitCounter.computeIfAbsent(key, k -> new AtomicInteger(0));
        return counter.incrementAndGet() <= MAX_SCALE_UP_RATE_PER_MINUTE;
    }

    public void resetRateLimit(String workloadKey) {
        AtomicInteger counter = rateLimitCounter.get(workloadKey);
        if (counter != null) {
            counter.set(0);
        }
    }

    private String workloadKey(WorkloadInfo workload) {
        return workload.namespace() + "/" + workload.name();
    }

    private ScalingDecision createDecision(WorkloadInfo workload, int current, int target,
                                            ScalingDecision.ScalingAction action,
                                            ScalingDecision.ScalingTrigger trigger,
                                            String reason) {
        return new ScalingDecision(
            UUID.randomUUID(), workload.name(), workload.namespace(),
            workload.clusterId(), workload.kind(), action,
            current, target, reason, 0, null, trigger,
            Instant.now(), null, ScalingDecision.ScalingStatus.PENDING
        );
    }

    private String buildScaleUpReason(HealthScore hs, PodMetrics m) {
        List<String> reasons = new ArrayList<>();
        if (hs.value() < HEALTH_SCORE_SCALE_UP_THRESHOLD) reasons.add("health=" + hs.value());
        if (m.cpuUsagePercent() > CPU_SCALE_UP_THRESHOLD) reasons.add("cpu=" + String.format("%.1f%%", m.cpuUsagePercent()));
        if (m.memoryUsagePercent() > MEMORY_SCALE_UP_THRESHOLD) reasons.add("mem=" + String.format("%.1f%%", m.memoryUsagePercent()));
        if (m.responseLatencyMs() > 1000) reasons.add("latency=" + String.format("%.0fms", m.responseLatencyMs()));
        return "ScaleUp: " + String.join(", ", reasons);
    }

    private String buildScaleDownReason(HealthScore hs, PodMetrics m) {
        return "ScaleDown: health=" + hs.value()
            + " cpu=" + String.format("%.1f%%", m.cpuUsagePercent())
            + " mem=" + String.format("%.1f%%", m.memoryUsagePercent());
    }

    public record WorkloadInfo(
        String name,
        String namespace,
        String clusterId,
        String kind,
        int currentReplicas,
        int minReplicas,
        int maxReplicas,
        Map<String, String> labels
    ) {}
}
