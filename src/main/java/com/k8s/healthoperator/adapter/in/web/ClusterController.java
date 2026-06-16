package com.k8s.healthoperator.adapter.in.web;

import com.k8s.healthoperator.application.port.out.KubernetesPort;
import io.fabric8.kubernetes.api.model.Node;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/clusters")
@RequiredArgsConstructor
public class ClusterController {

    private final KubernetesPort kubernetesPort;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PLATFORM_ENGINEER', 'DEVELOPER', 'READ_ONLY')")
    public ResponseEntity<Page<Map<String, Object>>> listClusters(Pageable pageable) {
        List<Node> nodes = kubernetesPort.listNodes();
        List<Map<String, Object>> clusters = List.of(Map.of(
            "id", "default",
            "name", "primary-cluster",
            "nodes", nodes.size(),
            "status", "Active"
        ));
        return ResponseEntity.ok(new PageImpl<>(clusters, pageable, clusters.size()));
    }

    @GetMapping("/{clusterId}/health")
    @PreAuthorize("hasAnyRole('ADMIN', 'PLATFORM_ENGINEER')")
    public ResponseEntity<Map<String, Object>> getClusterHealth(@PathVariable String clusterId) {
        List<Node> nodes = kubernetesPort.listNodes();
        long healthyNodes = nodes.stream()
            .filter(n -> n.getStatus().getConditions().stream()
                .anyMatch(c -> "Ready".equals(c.getType()) && "True".equals(c.getStatus())))
            .count();

        return ResponseEntity.ok(Map.of(
            "clusterId", clusterId,
            "totalNodes", nodes.size(),
            "healthyNodes", healthyNodes,
            "unhealthyNodes", nodes.size() - healthyNodes,
            "status", healthyNodes == nodes.size() ? "Healthy" : "Degraded"
        ));
    }

    @GetMapping("/{clusterId}/nodes")
    @PreAuthorize("hasAnyRole('ADMIN', 'PLATFORM_ENGINEER', 'DEVELOPER')")
    public ResponseEntity<List<Map<String, Object>>> getClusterNodes(@PathVariable String clusterId) {
        List<Node> nodes = kubernetesPort.listNodes();
        List<Map<String, Object>> nodeData = nodes.stream().map(node -> {
            boolean ready = node.getStatus().getConditions().stream()
                .anyMatch(c -> "Ready".equals(c.getType()) && "True".equals(c.getStatus()));
            return Map.of(
                "name", node.getMetadata().getName(),
                "ready", ready,
                "capacity", node.getStatus().getCapacity()
            );
        }).toList();
        return ResponseEntity.ok(nodeData);
    }
}
