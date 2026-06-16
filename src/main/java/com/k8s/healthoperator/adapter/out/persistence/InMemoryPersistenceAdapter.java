package com.k8s.healthoperator.adapter.out.persistence;

import com.k8s.healthoperator.application.port.out.PersistencePort;
import com.k8s.healthoperator.domain.model.*;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

@Component
@ConditionalOnMissingBean(name = "jpaPersistenceAdapter")
@Slf4j
public class InMemoryPersistenceAdapter implements PersistencePort {

    private final List<HealthScore> healthScores = new CopyOnWriteArrayList<>();
    private final List<Incident> incidents = new CopyOnWriteArrayList<>();
    private final List<ScalingDecision> scalingDecisions = new CopyOnWriteArrayList<>();
    private final Map<String, List<PodMetrics>> podMetricsMap = new ConcurrentHashMap<>();

    @PostConstruct
    void init() {
        log.info("InMemoryPersistenceAdapter initialized - data will not persist across restarts");
        seedSampleData();
    }

    @Override
    public void saveHealthScore(HealthScore score) {
        healthScores.add(score);
    }

    @Override
    public void saveIncident(Incident incident) {
        incidents.add(incident);
    }

    @Override
    public void saveScalingDecision(ScalingDecision decision) {
        scalingDecisions.add(decision);
    }

    @Override
    public void savePodMetrics(PodMetrics metrics, String podName, String namespace) {
        String key = namespace + "/" + podName;
        podMetricsMap.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>()).add(metrics);
    }

    @Override
    public List<HealthScore> findRecentHealthScores(String podName, int limit) {
        var list = new ArrayList<>(healthScores);
        Collections.reverse(list);
        return list.stream().limit(limit).collect(Collectors.toList());
    }

    @Override
    public List<ScalingDecision> findRecentScalingDecisions(String workloadName, int limit) {
        return scalingDecisions.stream()
            .filter(d -> workloadName == null || d.workloadName().equals(workloadName))
            .sorted(Comparator.comparing(ScalingDecision::decidedAt).reversed())
            .limit(limit)
            .collect(Collectors.toList());
    }

    @Override
    public List<Incident> findActiveIncidents(String namespace) {
        return incidents.stream()
            .filter(i -> namespace == null || i.namespace().equals(namespace))
            .sorted(Comparator.comparing(Incident::detectedAt).reversed())
            .collect(Collectors.toList());
    }

    @Override
    public Optional<Incident> findIncidentById(UUID id) {
        return incidents.stream()
            .filter(i -> i.id().equals(id))
            .findFirst();
    }

    @Override
    public List<PodMetrics> findMetricsHistory(String podName, String namespace, Instant from, Instant to) {
        String key = namespace + "/" + podName;
        return podMetricsMap.getOrDefault(key, List.of()).stream()
            .filter(m -> from == null || !m.collectedAt().isBefore(from))
            .filter(m -> to == null || !m.collectedAt().isAfter(to))
            .sorted(Comparator.comparing(PodMetrics::collectedAt).reversed())
            .collect(Collectors.toList());
    }

    private void seedSampleData() {
        Instant now = Instant.now();

        for (int i = 1; i <= 5; i++) {
            var score = HealthScore.builder()
                .cpuScore(70 + (i * 5))
                .memoryScore(60 + (i * 3))
                .restartScore(90)
                .probeScore(85)
                .errorRateScore(95)
                .latencyScore(80)
                .nodeHealthScore(90)
                .build();

            healthScores.add(score);
        }

        scalingDecisions.add(new ScalingDecision(
            UUID.randomUUID(), "nginx-deployment", "default", "cluster-1",
            "Deployment", ScalingDecision.ScalingAction.SCALE_UP, 2, 4,
            "CPU > 75% threshold", 45.0, null,
            ScalingDecision.ScalingTrigger.CPU_THRESHOLD, now.minusSeconds(60), now,
            ScalingDecision.ScalingStatus.COMPLETED
        ));
        scalingDecisions.add(new ScalingDecision(
            UUID.randomUUID(), "api-service", "default", "cluster-1",
            "Deployment", ScalingDecision.ScalingAction.SCALE_DOWN, 6, 3,
            "Health > 90, low traffic", 92.0, null,
            ScalingDecision.ScalingTrigger.HEALTH_SCORE, now.minusSeconds(300), now,
            ScalingDecision.ScalingStatus.COMPLETED
        ));

        incidents.add(new Incident(
            UUID.randomUUID(), "CrashLoopBackOff - nginx-abc123", "Container restarting repeatedly",
            "nginx-abc123", "default", "cluster-1", "nginx-deployment",
            Incident.IncidentSeverity.CRITICAL, Incident.IncidentStatus.MITIGATING,
            List.of("nginx"), "OOMKilled - memory limit exceeded",
            "Increased memory limit to 512Mi", now.minusSeconds(600), null, now, now
        ));
        incidents.add(new Incident(
            UUID.randomUUID(), "Node Lost - worker-3", "Node unreachable for 5 minutes",
            "prometheus-xyz", "monitoring", "cluster-1", "prometheus-statefulset",
            Incident.IncidentSeverity.HIGH, Incident.IncidentStatus.RESOLVED,
            List.of("prometheus"), "Network partition",
            "Node rejoined cluster", now.minusSeconds(3600), now.minusSeconds(1800), now, now
        ));

        String[] pods = {"nginx-abc123", "api-service-def456", "redis-ghi789", "postgres-jkl012"};
        for (String pod : pods) {
            podMetricsMap.put("default/" + pod, List.of(
                new PodMetrics(45.2, 62.1, 0, true, true, 0, 120.5, 0.998, 1024L, 2048L, 0L, now.minusSeconds(30)),
                new PodMetrics(48.7, 65.3, 0, true, true, 1, 135.2, 0.995, 1100L, 2100L, 0L, now.minusSeconds(60)),
                new PodMetrics(72.3, 81.5, 2, true, true, 3, 450.8, 0.980, 1500L, 3000L, 0L, now.minusSeconds(90))
            ));
        }

        log.info("Seeded {} health scores, {} scaling decisions, {} incidents, {} pod metrics",
            healthScores.size(), scalingDecisions.size(), incidents.size(),
            podMetricsMap.values().stream().mapToInt(List::size).sum());
    }
}
