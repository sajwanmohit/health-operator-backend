package com.k8s.healthoperator.application.port.out;

import com.k8s.healthoperator.domain.model.PodMetrics;
import com.k8s.healthoperator.domain.model.PodStatus;
import io.fabric8.kubernetes.api.model.Node;
import io.fabric8.kubernetes.api.model.Pod;
import io.fabric8.kubernetes.api.model.apps.Deployment;
import io.fabric8.kubernetes.api.model.apps.StatefulSet;
import io.fabric8.kubernetes.api.model.autoscaling.v2.HorizontalPodAutoscaler;

import java.util.List;
import java.util.Map;

public interface KubernetesPort {
    PodMetrics collectPodMetrics(Pod pod);
    PodStatus determinePodStatus(Pod pod);
    List<Pod> listPods(String namespace);
    List<Deployment> listDeployments(String namespace);
    List<StatefulSet> listStatefulSets(String namespace);
    List<Node> listNodes();
    List<HorizontalPodAutoscaler> listHPAs(String namespace);
    Map<String, Object> getNodeHealth(String nodeName);
}
