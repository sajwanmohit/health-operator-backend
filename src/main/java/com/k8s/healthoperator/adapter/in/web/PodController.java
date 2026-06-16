package com.k8s.healthoperator.adapter.in.web;

import com.k8s.healthoperator.application.port.out.KubernetesPort;
import com.k8s.healthoperator.application.port.out.PersistencePort;
import com.k8s.healthoperator.application.service.HealthAssessmentService;
import com.k8s.healthoperator.domain.model.*;
import io.fabric8.kubernetes.api.model.Pod;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/pods")
@RequiredArgsConstructor
public class PodController {

    private final KubernetesPort kubernetesPort;
    private final HealthAssessmentService healthAssessmentService;
    private final PersistencePort persistencePort;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PLATFORM_ENGINEER', 'DEVELOPER', 'READ_ONLY')")
    public ResponseEntity<Page<Map<String, Object>>> listPods(
            @RequestParam(required = false) String namespace,
            @RequestParam(required = false) String status,
            Pageable pageable) {
        List<Pod> pods = kubernetesPort.listPods(namespace);

        List<Map<String, Object>> podData = pods.stream()
            .filter(p -> status == null || status.isEmpty() || p.getStatus().getPhase().equalsIgnoreCase(status))
            .map(this::mapPod)
            .collect(Collectors.toList());

        int start = (int) pageable.getOffset();
        int end = Math.min(start + pageable.getPageSize(), podData.size());
        List<Map<String, Object>> pageContent = start < end ? podData.subList(start, end) : List.of();

        return ResponseEntity.ok(new PageImpl<>(pageContent, pageable, podData.size()));
    }

    @GetMapping("/{namespace}/{podName}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PLATFORM_ENGINEER', 'DEVELOPER', 'READ_ONLY')")
    public ResponseEntity<Map<String, Object>> getPod(
            @PathVariable String namespace,
            @PathVariable String podName) {
        List<Pod> pods = kubernetesPort.listPods(namespace);
        return pods.stream()
            .filter(p -> p.getMetadata().getName().equals(podName))
            .findFirst()
            .map(pod -> ResponseEntity.ok(mapPod(pod)))
            .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{namespace}/{podName}/health")
    @PreAuthorize("hasAnyRole('ADMIN', 'PLATFORM_ENGINEER', 'DEVELOPER')")
    public ResponseEntity<Map<String, Object>> getPodHealth(
            @PathVariable String namespace,
            @PathVariable String podName) {
        List<Pod> pods = kubernetesPort.listPods(namespace);
        return pods.stream()
            .filter(p -> p.getMetadata().getName().equals(podName))
            .findFirst()
            .map(pod -> {
                var metrics = kubernetesPort.collectPodMetrics(pod);
                var status = kubernetesPort.determinePodStatus(pod);
                var score = healthAssessmentService.assessHealth(metrics, status);
                var prediction = healthAssessmentService.predictHealthTrend(podName, namespace);
                Map<String, Object> result = new HashMap<>();
                result.put("podName", podName);
                result.put("namespace", namespace);
                result.put("healthScore", score);
                result.put("metrics", metrics);
                result.put("prediction", prediction);
                return ResponseEntity.ok(result);
            })
            .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{namespace}/{podName}/metrics")
    @PreAuthorize("hasAnyRole('ADMIN', 'PLATFORM_ENGINEER', 'DEVELOPER', 'READ_ONLY')")
    public ResponseEntity<List<PodMetrics>> getPodMetricsHistory(
            @PathVariable String namespace,
            @PathVariable String podName,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        var metrics = persistencePort.findMetricsHistory(podName, namespace, null, null);
        return ResponseEntity.ok(metrics);
    }

    private Map<String, Object> mapPod(Pod pod) {
        var metrics = kubernetesPort.collectPodMetrics(pod);
        var status = kubernetesPort.determinePodStatus(pod);
        var score = healthAssessmentService.assessHealth(metrics, status);

        Map<String, Object> result = new HashMap<>();
        result.put("name", pod.getMetadata().getName());
        result.put("namespace", pod.getMetadata().getNamespace());
        result.put("nodeName", pod.getSpec().getNodeName());
        result.put("status", status);
        result.put("healthScore", score.value());
        result.put("healthLevel", score.level());
        result.put("cpuUsage", metrics.cpuUsagePercent());
        result.put("memoryUsage", metrics.memoryUsagePercent());
        result.put("restartCount", metrics.restartCount());
        result.put("ready", metrics.readinessProbePassing());
        result.put("createdAt", pod.getMetadata().getCreationTimestamp());
        result.put("labels", pod.getMetadata().getLabels());
        return result;
    }
}
