package com.k8s.healthoperator.adapter.out.cache;

import com.k8s.healthoperator.application.port.out.MetricsPort;
import com.k8s.healthoperator.domain.model.Incident;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Gauge;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

@Component
@Slf4j
public class PrometheusMetricsAdapter implements MetricsPort {

    private final Counter scalingDecisionsTotal;
    private final Counter unhealthyPodsTotal;
    private final Counter podRestartsTotal;
    private final Counter incidentsTotal;
    private final Map<String, AtomicReference<Double>> healthScores = new ConcurrentHashMap<>();

    public PrometheusMetricsAdapter(MeterRegistry meterRegistry) {
        this.scalingDecisionsTotal = Counter.builder("scaling_decisions_total")
            .description("Total number of scaling decisions")
            .register(meterRegistry);

        this.unhealthyPodsTotal = Counter.builder("unhealthy_pods_total")
            .description("Total number of unhealthy pods detected")
            .register(meterRegistry);

        this.podRestartsTotal = Counter.builder("pod_restarts_total")
            .description("Total number of pod restarts")
            .register(meterRegistry);

        this.incidentsTotal = Counter.builder("incidents_total")
            .description("Total number of incidents")
            .register(meterRegistry);

        Gauge.builder("pod_health_score", healthScores, map -> {
            double sum = map.values().stream()
                .mapToDouble(ref -> ref.get())
                .sum();
            return map.isEmpty() ? 0 : sum / map.size();
        }).description("Average pod health score").register(meterRegistry);
    }

    @Override
    public void recordHealthScore(String podName, String namespace, double score) {
        String key = namespace + "/" + podName;
        healthScores.computeIfAbsent(key, k -> new AtomicReference<>(score))
            .set(score);
    }

    @Override
    public void recordScalingDecision(String workload, String action, int fromReplicas, int toReplicas) {
        scalingDecisionsTotal.increment();
        log.info("Scaling decision: {} {} -> {} ({} replicas)", workload, action, fromReplicas, toReplicas);
    }

    @Override
    public void recordUnhealthyPod(String podName, String namespace, String reason) {
        unhealthyPodsTotal.increment();
        log.warn("Unhealthy pod: {}/{} reason: {}", namespace, podName, reason);
    }

    @Override
    public void recordPodRestart(String podName, String namespace) {
        podRestartsTotal.increment();
    }

    @Override
    public void recordPredictionAccuracy(String metricName, double predicted, double actual) {
        double accuracy = 100 - (Math.abs(predicted - actual) / Math.max(actual, 0.01) * 100);
        log.debug("Prediction accuracy for {}: {:.2f}% (predicted={}, actual={})", metricName, accuracy, predicted, actual);
    }

    @Override
    public void recordIncident(Incident incident) {
        incidentsTotal.increment();
        log.warn("Incident recorded: {} severity={}", incident.title(), incident.severity());
    }
}
