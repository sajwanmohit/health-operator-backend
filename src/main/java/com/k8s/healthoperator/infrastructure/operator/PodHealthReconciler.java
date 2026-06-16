package com.k8s.healthoperator.infrastructure.operator;

import com.k8s.healthoperator.application.port.out.KubernetesPort;
import com.k8s.healthoperator.application.port.out.MetricsPort;
import com.k8s.healthoperator.application.port.out.ScalingPort;
import com.k8s.healthoperator.application.service.HealthAssessmentService;
import com.k8s.healthoperator.domain.model.*;
import io.fabric8.kubernetes.api.model.Pod;
import io.javaoperatorsdk.operator.api.reconciler.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;

@Component
@Slf4j
@ControllerConfiguration
@RequiredArgsConstructor
public class PodHealthReconciler implements Reconciler<Pod> {

    private final HealthAssessmentService healthAssessmentService;
    private final KubernetesPort kubernetesPort;
    private final MetricsPort metricsPort;
    private final ScalingPort scalingPort;

    @Override
    public UpdateControl<Pod> reconcile(Pod pod, Context<Pod> context) {
        String podName = pod.getMetadata().getName();
        String namespace = pod.getMetadata().getNamespace();
        log.info("Reconciling pod {}/{}", namespace, podName);

        try {
            PodMetrics metrics = kubernetesPort.collectPodMetrics(pod);
            PodStatus status = kubernetesPort.determinePodStatus(pod);
            HealthScore healthScore = healthAssessmentService.assessHealth(metrics, status);
            metricsPort.recordHealthScore(podName, namespace, healthScore.value());

            boolean critical = healthScore.value() < 30;
            if (critical) {
                Incident incident = healthAssessmentService.createIncident(pod, healthScore, metrics);
                metricsPort.recordIncident(incident);

                if (status == PodStatus.CRASH_LOOP_BACK_OFF || status == PodStatus.OOM_KILLED) {
                    CompletableFuture.runAsync(() -> scalingPort.quarantinePod(pod));
                } else if (status == PodStatus.NODE_LOST) {
                    CompletableFuture.runAsync(() -> scalingPort.evictFromNode(pod.getSpec().getNodeName()));
                }
            }
            return UpdateControl.noUpdate();
        } catch (Exception e) {
            log.error("Error reconciling pod {}/{}", namespace, podName, e);
            return UpdateControl.noUpdate();
        }
    }
}
