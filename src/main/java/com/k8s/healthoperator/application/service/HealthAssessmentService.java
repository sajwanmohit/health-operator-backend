package com.k8s.healthoperator.application.service;

import com.k8s.healthoperator.application.port.out.KubernetesPort;
import com.k8s.healthoperator.application.port.out.MetricsPort;
import com.k8s.healthoperator.application.port.out.PersistencePort;
import com.k8s.healthoperator.domain.model.*;
import com.k8s.healthoperator.domain.policy.HealthIntelligenceEngine;
import com.k8s.healthoperator.domain.policy.ScalingDecisionEngine;
import com.k8s.healthoperator.domain.policy.PredictionEngine;
import io.fabric8.kubernetes.api.model.Pod;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class HealthAssessmentService {

    private final HealthIntelligenceEngine healthEngine;
    private final ScalingDecisionEngine scalingEngine;
    private final PredictionEngine predictionEngine;
    private final KubernetesPort kubernetesPort;
    private final MetricsPort metricsPort;
    private final PersistencePort persistencePort;

    @Transactional
    public HealthScore assessHealth(PodMetrics metrics, PodStatus status) {
        HealthScore score = healthEngine.calculateHealthScore(metrics, status);
        persistencePort.saveHealthScore(score);
        metricsPort.recordHealthScore("pod", "namespace", score.value());
        log.debug("Health score calculated: {}", score);
        return score;
    }

    @Transactional
    public Optional<ScalingDecision> evaluateScaling(Pod pod, HealthScore healthScore, PodMetrics metrics) {
        String workloadName = extractWorkloadName(pod);
        String namespace = pod.getMetadata().getNamespace();
        String kind = extractWorkloadKind(pod);

        List<HealthScore> recentScores = persistencePort.findRecentHealthScores(
            pod.getMetadata().getName(), 10);

        ScalingDecisionEngine.WorkloadInfo workload = new ScalingDecisionEngine.WorkloadInfo(
            workloadName, namespace, "default", kind,
            getCurrentReplicas(workloadName, namespace, kind),
            1, 100, pod.getMetadata().getLabels()
        );

        return scalingEngine.evaluate(healthScore, metrics, workload, recentScores);
    }

    public Incident createIncident(Pod pod, HealthScore healthScore, PodMetrics metrics) {
        Incident incident = new Incident(
            UUID.randomUUID(),
            "Unhealthy pod detected: " + pod.getMetadata().getName(),
            "Health score: " + healthScore.value()
                + ", CPU: " + String.format("%.1f%%", metrics.cpuUsagePercent())
                + ", Memory: " + String.format("%.1f%%", metrics.memoryUsagePercent())
                + ", Restarts: " + metrics.restartCount(),
            pod.getMetadata().getName(),
            pod.getMetadata().getNamespace(),
            "default",
            extractWorkloadName(pod),
            healthScore.value() < 30 ? Incident.IncidentSeverity.CRITICAL : Incident.IncidentSeverity.HIGH,
            Incident.IncidentStatus.DETECTED,
            List.of(),
            null,
            null,
            Instant.now(),
            null,
            Instant.now(),
            Instant.now()
        );
        persistencePort.saveIncident(incident);
        return incident;
    }

    public PredictionEngine.PredictionResult predictHealthTrend(String podName, String namespace) {
        List<HealthScore> scores = persistencePort.findRecentHealthScores(podName, 50);
        List<Double> values = scores.stream()
            .map(HealthScore::value)
            .collect(Collectors.toList());
        return predictionEngine.predict(values, 10);
    }

    private String extractWorkloadName(Pod pod) {
        if (pod.getMetadata().getOwnerReferences() != null && !pod.getMetadata().getOwnerReferences().isEmpty()) {
            return pod.getMetadata().getOwnerReferences().get(0).getName();
        }
        return pod.getMetadata().getGenerateName();
    }

    private String extractWorkloadKind(Pod pod) {
        if (pod.getMetadata().getOwnerReferences() != null && !pod.getMetadata().getOwnerReferences().isEmpty()) {
            return pod.getMetadata().getOwnerReferences().get(0).getKind();
        }
        return "Pod";
    }

    private int getCurrentReplicas(String name, String namespace, String kind) {
        try {
            return switch (kind) {
                case "Deployment" ->
                    kubernetesPort.listDeployments(namespace).stream()
                        .filter(d -> d.getMetadata().getName().equals(name))
                        .mapToInt(d -> d.getStatus().getReplicas())
                        .findFirst().orElse(1);
                case "StatefulSet" ->
                    kubernetesPort.listStatefulSets(namespace).stream()
                        .filter(s -> s.getMetadata().getName().equals(name))
                        .mapToInt(s -> s.getStatus().getReplicas())
                        .findFirst().orElse(1);
                default -> 1;
            };
        } catch (Exception e) {
            log.warn("Failed to get replicas for {}/{}: {}", namespace, name, e.getMessage());
            return 1;
        }
    }
}
