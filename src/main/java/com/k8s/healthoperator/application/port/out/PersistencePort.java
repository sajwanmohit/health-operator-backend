package com.k8s.healthoperator.application.port.out;

import com.k8s.healthoperator.domain.model.*;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PersistencePort {
    void saveHealthScore(HealthScore score);
    void saveIncident(Incident incident);
    void saveScalingDecision(ScalingDecision decision);
    void savePodMetrics(PodMetrics metrics, String podName, String namespace);
    List<HealthScore> findRecentHealthScores(String podName, int limit);
    List<ScalingDecision> findRecentScalingDecisions(String workloadName, int limit);
    List<Incident> findActiveIncidents(String namespace);
    Optional<Incident> findIncidentById(UUID id);
    List<PodMetrics> findMetricsHistory(String podName, String namespace, Instant from, Instant to);
}
