package com.k8s.healthoperator.application.port.out;

import io.fabric8.kubernetes.api.model.Pod;

public interface ScalingPort {
    void scaleDeployment(String name, String namespace, int replicas);
    void scaleStatefulSet(String name, String namespace, int replicas);
    void deletePod(String name, String namespace);
    void quarantinePod(Pod pod);
    void evictFromNode(String nodeName);
}
