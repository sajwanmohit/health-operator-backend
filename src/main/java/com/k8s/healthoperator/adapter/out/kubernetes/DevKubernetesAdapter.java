package com.k8s.healthoperator.adapter.out.kubernetes;

import com.k8s.healthoperator.application.port.out.KubernetesPort;
import com.k8s.healthoperator.application.port.out.ScalingPort;
import com.k8s.healthoperator.domain.model.PodMetrics;
import com.k8s.healthoperator.domain.model.PodStatus;
import io.fabric8.kubernetes.api.model.Node;
import io.fabric8.kubernetes.api.model.Pod;
import io.fabric8.kubernetes.api.model.apps.Deployment;
import io.fabric8.kubernetes.api.model.apps.StatefulSet;
import io.fabric8.kubernetes.api.model.autoscaling.v2.HorizontalPodAutoscaler;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Component
@Profile("dev")
@ConditionalOnMissingBean(type = "io.fabric8.kubernetes.client.KubernetesClient")
@Slf4j
public class DevKubernetesAdapter implements KubernetesPort, ScalingPort {

    private final List<Map<String, Object>> simulatedPods = new CopyOnWriteArrayList<>();

    @PostConstruct
    void init() {
        log.info("DevKubernetesAdapter initialized - simulating 10 pods for development");
        String[] pods = {"nginx-frontend", "api-gateway", "user-service", "payment-service",
                         "inventory-service", "notification-service", "redis-cache", "postgres-db",
                         "prometheus-server", "grafana-dashboard"};
        String[] nodes = {"node-1", "node-2", "node-3"};
        String[] namespaces = {"default", "default", "default", "payments", "inventory",
                              "notifications", "cache", "database", "monitoring", "monitoring"};

        for (int i = 0; i < pods.length; i++) {
            Map<String, Object> pod = new HashMap<>();
            pod.put("name", pods[i] + "-" + UUID.randomUUID().toString().substring(0, 8));
            pod.put("namespace", namespaces[i]);
            pod.put("node", nodes[i % 3]);
            pod.put("cpu", ThreadLocalRandom.current().nextDouble(15, 95));
            pod.put("memory", ThreadLocalRandom.current().nextDouble(25, 90));
            pod.put("restarts", ThreadLocalRandom.current().nextInt(0, 8));
            pod.put("ready", ThreadLocalRandom.current().nextDouble() > 0.15);
            pod.put("live", ThreadLocalRandom.current().nextDouble() > 0.1);
            pod.put("latency", ThreadLocalRandom.current().nextDouble(10, 1500));
            pod.put("successRate", ThreadLocalRandom.current().nextDouble(0.85, 1.0));
            pod.put("phase", podReadyState());
            pod.put("createdAt", Instant.now().minusSeconds(ThreadLocalRandom.current().nextInt(3600, 86400 * 7)));
            simulatedPods.add(pod);
        }
        log.info("Created {} simulated pods for development", simulatedPods.size());
    }

    private String podReadyState() {
        double r = ThreadLocalRandom.current().nextDouble();
        if (r < 0.75) return "Running";
        if (r < 0.85) return "Pending";
        if (r < 0.93) return "CrashLoopBackOff";
        if (r < 0.97) return "OOMKilled";
        return "Evicted";
    }

    @Override
    public PodMetrics collectPodMetrics(Pod pod) {
        String podName = pod.getMetadata().getName();
        return simulatedPods.stream()
            .filter(p -> p.get("name").equals(podName))
            .findFirst()
            .map(p -> new PodMetrics(
                (double) p.get("cpu"), (double) p.get("memory"),
                (int) p.get("restarts"), (boolean) p.get("ready"),
                (boolean) p.get("live"), ThreadLocalRandom.current().nextInt(0, 20),
                (double) p.get("latency"), (double) p.get("successRate"),
                0L, 0L, 0L, Instant.now()
            ))
            .orElse(new PodMetrics(50, 50, 0, true, true, 0, 100, 0.99, 0, 0, 0, Instant.now()));
    }

    @Override
    public PodStatus determinePodStatus(Pod pod) {
        String podName = pod.getMetadata().getName();
        return simulatedPods.stream()
            .filter(p -> p.get("name").equals(podName))
            .findFirst()
            .map(p -> {
                String phase = (String) p.get("phase");
                if ("CrashLoopBackOff".equals(phase)) return PodStatus.CRASH_LOOP_BACK_OFF;
                if ("OOMKilled".equals(phase)) return PodStatus.OOM_KILLED;
                if ("Evicted".equals(phase)) return PodStatus.EVICTED;
                if ("Pending".equals(phase)) return PodStatus.PENDING;
                if ("Running".equals(phase)) return PodStatus.RUNNING;
                return PodStatus.UNKNOWN;
            })
            .orElse(PodStatus.RUNNING);
    }

    @Override
    public List<Pod> listPods(String namespace) {
        return simulatedPods.stream()
            .filter(p -> namespace == null || namespace.isEmpty() || p.get("namespace").equals(namespace))
            .map(this::toK8sPod)
            .collect(Collectors.toList());
    }

    @Override
    public List<Deployment> listDeployments(String namespace) {
        return List.of();
    }

    @Override
    public List<StatefulSet> listStatefulSets(String namespace) {
        return List.of();
    }

    @Override
    public List<Node> listNodes() {
        return List.of();
    }

    @Override
    public List<HorizontalPodAutoscaler> listHPAs(String namespace) {
        return List.of();
    }

    @Override
    public Map<String, Object> getNodeHealth(String nodeName) {
        return Map.of("healthy", true, "ready", true);
    }

    @Override
    public void scaleDeployment(String name, String namespace, int replicas) {
        log.info("[DEV] Scaled deployment {}/{} to {} replicas", namespace, name, replicas);
    }

    @Override
    public void scaleStatefulSet(String name, String namespace, int replicas) {
        log.info("[DEV] Scaled statefulset {}/{} to {} replicas", namespace, name, replicas);
    }

    @Override
    public void deletePod(String name, String namespace) {
        simulatedPods.removeIf(p -> p.get("name").equals(name) && p.get("namespace").equals(namespace));
        log.info("[DEV] Deleted pod {}/{}", namespace, name);
    }

    @Override
    public void quarantinePod(Pod pod) {
        String name = pod.getMetadata().getName();
        String ns = pod.getMetadata().getNamespace();
        simulatedPods.stream()
            .filter(p -> p.get("name").equals(name))
            .findFirst()
            .ifPresent(p -> p.put("phase", "Quarantined"));
        log.warn("[DEV] Quarantined pod {}/{}", ns, name);
    }

    @Override
    public void evictFromNode(String nodeName) {
        simulatedPods.stream()
            .filter(p -> p.get("node").equals(nodeName))
            .forEach(p -> p.put("phase", "Evicted"));
        log.info("[DEV] Evicted all pods from node {}", nodeName);
    }

    private Pod toK8sPod(Map<String, Object> p) {
        Pod pod = new Pod();
        io.fabric8.kubernetes.api.model.ObjectMeta meta = new io.fabric8.kubernetes.api.model.ObjectMeta();
        meta.setName((String) p.get("name"));
        meta.setNamespace((String) p.get("namespace"));
        meta.setCreationTimestamp(p.get("createdAt").toString());
        String labels = "{\"app\":\"" + ((String) p.get("name")).replaceAll("-[^-]+$", "") + "\"}";
        meta.setLabels(Map.of("app", ((String) p.get("name")).replaceAll("-[^-]+$", "")));
        pod.setMetadata(meta);

        io.fabric8.kubernetes.api.model.PodSpec spec = new io.fabric8.kubernetes.api.model.PodSpec();
        spec.setNodeName((String) p.get("node"));
        pod.setSpec(spec);

        io.fabric8.kubernetes.api.model.PodStatus status = new io.fabric8.kubernetes.api.model.PodStatus();
        status.setPhase((String) p.get("phase"));
        pod.setStatus(status);
        return pod;
    }
}
