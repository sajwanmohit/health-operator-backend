package com.k8s.healthoperator.application.port.out;

import com.k8s.healthoperator.domain.model.Incident;

public interface MetricsPort {
    void recordHealthScore(String podName, String namespace, double score);
    void recordScalingDecision(String workload, String action, int fromReplicas, int toReplicas);
    void recordUnhealthyPod(String podName, String namespace, String reason);
    void recordPodRestart(String podName, String namespace);
    void recordPredictionAccuracy(String metricName, double predicted, double actual);
    void recordIncident(Incident incident);
}
