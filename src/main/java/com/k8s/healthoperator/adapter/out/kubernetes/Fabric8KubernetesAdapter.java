package com.k8s.healthoperator.adapter.out.kubernetes;

import com.k8s.healthoperator.application.port.out.KubernetesPort;
import com.k8s.healthoperator.application.port.out.ScalingPort;
import com.k8s.healthoperator.domain.model.PodMetrics;
import com.k8s.healthoperator.domain.model.PodStatus;
import io.fabric8.kubernetes.api.model.*;
import io.fabric8.kubernetes.api.model.apps.Deployment;
import io.fabric8.kubernetes.api.model.apps.StatefulSet;
import io.fabric8.kubernetes.api.model.autoscaling.v2.HorizontalPodAutoscaler;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.dsl.base.PatchContext;
import io.fabric8.kubernetes.client.dsl.base.PatchType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Component
@ConditionalOnBean(KubernetesClient.class)
@RequiredArgsConstructor
@Slf4j
public class Fabric8KubernetesAdapter implements KubernetesPort, ScalingPort {

    private final KubernetesClient kubernetesClient;

    @Override
    public PodMetrics collectPodMetrics(io.fabric8.kubernetes.api.model.Pod pod) {
        String podName = pod.getMetadata().getName();
        String namespace = pod.getMetadata().getNamespace();

        try {
            var metrics = kubernetesClient.top().pods()
                .inNamespace(namespace)
                .withName(podName)
                .metric();

            List<ContainerStatus> containerStatuses = pod.getStatus().getContainerStatuses();
            long restartCount = containerStatuses != null ? containerStatuses.stream()
                .mapToInt(ContainerStatus::getRestartCount).sum() : 0;

            boolean ready = containerStatuses != null && containerStatuses.stream()
                .allMatch(cs -> Boolean.TRUE.equals(cs.getReady()));

            return new PodMetrics(
                extractCpuUsage(metrics),
                extractMemoryUsage(metrics),
                restartCount,
                ready, ready, 0, 0, 1.0, 0, 0, 0, Instant.now()
            );
        } catch (Exception e) {
            log.warn("Failed to collect metrics for pod {}/{}: {}", namespace, podName, e.getMessage());
            return new PodMetrics(0, 0, 0, true, true, 0, 0, 1.0, 0, 0, 0, Instant.now());
        }
    }

    @Override
    public PodStatus determinePodStatus(io.fabric8.kubernetes.api.model.Pod pod) {
        if (pod == null || pod.getStatus() == null) return PodStatus.UNKNOWN;

        String phase = pod.getStatus().getPhase();
        List<ContainerStatus> containerStatuses = pod.getStatus().getContainerStatuses();

        if (containerStatuses != null) {
            for (ContainerStatus cs : containerStatuses) {
                if (cs.getState() != null && cs.getState().getWaiting() != null) {
                    String reason = cs.getState().getWaiting().getReason();
                    if ("CrashLoopBackOff".equals(reason)) return PodStatus.CRASH_LOOP_BACK_OFF;
                    if ("ImagePullBackOff".equals(reason) || "ErrImagePull".equals(reason)) return PodStatus.IMAGE_PULL_ERROR;
                }
                if (cs.getState() != null && cs.getState().getTerminated() != null) {
                    String reason = cs.getState().getTerminated().getReason();
                    if ("OOMKilled".equals(reason)) return PodStatus.OOM_KILLED;
                    if ("Evicted".equals(reason)) return PodStatus.EVICTED;
                }
            }
        }

        if ("Running".equals(phase)) return PodStatus.RUNNING;
        if ("Pending".equals(phase)) return PodStatus.PENDING;
        if ("Succeeded".equals(phase)) return PodStatus.SUCCEEDED;
        if ("Failed".equals(phase)) return PodStatus.FAILED;
        return PodStatus.UNKNOWN;
    }

    @Override
    public List<io.fabric8.kubernetes.api.model.Pod> listPods(String namespace) {
        if (namespace != null && !namespace.isEmpty()) {
            return kubernetesClient.pods().inNamespace(namespace).list().getItems();
        }
        return kubernetesClient.pods().inAnyNamespace().list().getItems();
    }

    @Override
    public List<Deployment> listDeployments(String namespace) {
        if (namespace != null && !namespace.isEmpty()) {
            return kubernetesClient.apps().deployments().inNamespace(namespace).list().getItems();
        }
        return kubernetesClient.apps().deployments().inAnyNamespace().list().getItems();
    }

    @Override
    public List<StatefulSet> listStatefulSets(String namespace) {
        if (namespace != null && !namespace.isEmpty()) {
            return kubernetesClient.apps().statefulSets().inNamespace(namespace).list().getItems();
        }
        return kubernetesClient.apps().statefulSets().inAnyNamespace().list().getItems();
    }

    @Override
    public List<Node> listNodes() {
        return kubernetesClient.nodes().list().getItems();
    }

    @Override
    public List<HorizontalPodAutoscaler> listHPAs(String namespace) {
        if (namespace != null && !namespace.isEmpty()) {
            return kubernetesClient.autoscaling().v2().horizontalPodAutoscalers()
                .inNamespace(namespace).list().getItems();
        }
        return kubernetesClient.autoscaling().v2().horizontalPodAutoscalers()
            .inAnyNamespace().list().getItems();
    }

    @Override
    public void scaleDeployment(String name, String namespace, int replicas) {
        kubernetesClient.apps().deployments()
            .inNamespace(namespace).withName(name).scale(replicas);
        log.info("Scaled deployment {}/{} to {} replicas", namespace, name, replicas);
    }

    @Override
    public void scaleStatefulSet(String name, String namespace, int replicas) {
        kubernetesClient.apps().statefulSets()
            .inNamespace(namespace).withName(name).scale(replicas);
        log.info("Scaled statefulset {}/{} to {} replicas", namespace, name, replicas);
    }

    @Override
    public void deletePod(String name, String namespace) {
        kubernetesClient.pods().inNamespace(namespace).withName(name).delete();
        log.info("Deleted pod {}/{}", namespace, name);
    }

    @Override
    public void quarantinePod(io.fabric8.kubernetes.api.model.Pod pod) {
        String name = pod.getMetadata().getName();
        String namespace = pod.getMetadata().getNamespace();
        Map<String, String> labels = pod.getMetadata().getLabels();
        if (labels == null) labels = new HashMap<>();
        labels.put("health-operator/quarantined", "true");
        labels.put("health-operator/quarantine-reason", "unhealthy");
        labels.put("health-operator/quarantine-timestamp", Instant.now().toString());
        pod.getMetadata().setLabels(labels);
        kubernetesClient.pods().inNamespace(namespace).withName(name)
            .patch(PatchContext.of(PatchType.JSON_MERGE), pod);
        log.warn("Quarantined pod {}/{}", namespace, name);
    }

    @Override
    public void evictFromNode(String nodeName) {
        var podsOnNode = kubernetesClient.pods().inAnyNamespace()
            .withField("spec.nodeName", nodeName).list().getItems();
        for (var pod : podsOnNode) {
            try {
                kubernetesClient.pods().inNamespace(pod.getMetadata().getNamespace())
                    .withName(pod.getMetadata().getName()).evict();
                log.info("Evicted pod {}/{} from node {}", pod.getMetadata().getNamespace(),
                    pod.getMetadata().getName(), nodeName);
            } catch (Exception e) {
                log.error("Failed to evict pod {}/{}", pod.getMetadata().getNamespace(),
                    pod.getMetadata().getName(), e);
            }
        }
    }

    @Override
    public Map<String, Object> getNodeHealth(String nodeName) {
        Node node = kubernetesClient.nodes().withName(nodeName).get();
        if (node == null) return Map.of("healthy", false, "reason", "node not found");
        boolean ready = node.getStatus().getConditions().stream()
            .filter(c -> "Ready".equals(c.getType()))
            .anyMatch(c -> "True".equals(c.getStatus()));
        return Map.of("healthy", ready, "ready", ready);
    }

    double extractCpuUsage(io.fabric8.kubernetes.api.model.metrics.v1beta1.PodMetrics metrics) {
        if (metrics == null || metrics.getContainers() == null) return 0;
        return metrics.getContainers().stream()
            .mapToDouble(c -> {
                String cpu = c.getUsage().get("cpu") != null ? c.getUsage().get("cpu").getAmount() : "0";
                return parseCpuValue(cpu);
            }).sum();
    }

    double extractMemoryUsage(io.fabric8.kubernetes.api.model.metrics.v1beta1.PodMetrics metrics) {
        if (metrics == null || metrics.getContainers() == null) return 0;
        return metrics.getContainers().stream()
            .mapToDouble(c -> {
                String mem = c.getUsage().get("memory") != null ? c.getUsage().get("memory").getAmount() : "0";
                return parseMemoryValue(mem);
            }).sum();
    }

    double parseCpuValue(String cpu) {
        if (cpu == null || cpu.isEmpty()) return 0;
        if (cpu.endsWith("n")) return Double.parseDouble(cpu.replace("n", "")) / 1_000_000_000;
        if (cpu.endsWith("u")) return Double.parseDouble(cpu.replace("u", "")) / 1_000_000;
        if (cpu.endsWith("m")) return Double.parseDouble(cpu.replace("m", "")) / 1000;
        return Double.parseDouble(cpu);
    }

    double parseMemoryValue(String mem) {
        if (mem == null || mem.isEmpty()) return 0;
        if (mem.endsWith("Ki")) return Double.parseDouble(mem.replace("Ki", "")) / (1024.0 * 1024);
        if (mem.endsWith("Mi")) return Double.parseDouble(mem.replace("Mi", "")) / 1024.0;
        if (mem.endsWith("Gi")) return Double.parseDouble(mem.replace("Gi", ""));
        if (mem.endsWith("Ti")) return Double.parseDouble(mem.replace("Ti", "")) * 1024;
        return Double.parseDouble(mem) / (1024.0 * 1024 * 1024);
    }
}
