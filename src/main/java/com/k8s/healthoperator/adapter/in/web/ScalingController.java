package com.k8s.healthoperator.adapter.in.web;

import com.k8s.healthoperator.application.port.out.PersistencePort;
import com.k8s.healthoperator.domain.model.ScalingDecision;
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
@RequestMapping("/api/v1/scaling")
@RequiredArgsConstructor
public class ScalingController {

    private final PersistencePort persistencePort;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PLATFORM_ENGINEER', 'DEVELOPER', 'READ_ONLY')")
    public ResponseEntity<Page<ScalingDecision>> listScalingDecisions(Pageable pageable) {
        var decisions = persistencePort.findRecentScalingDecisions(null, 100);
        return ResponseEntity.ok(new PageImpl<>(decisions, pageable, decisions.size()));
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAnyRole('ADMIN', 'PLATFORM_ENGINEER')")
    public ResponseEntity<Map<String, Object>> getScalingStats() {
        var decisions = persistencePort.findRecentScalingDecisions(null, 1000);
        long scaleUpCount = decisions.stream()
            .filter(d -> d.action() == ScalingDecision.ScalingAction.SCALE_UP).count();
        long scaleDownCount = decisions.stream()
            .filter(d -> d.action() == ScalingDecision.ScalingAction.SCALE_DOWN).count();
        return ResponseEntity.ok(Map.of(
            "totalDecisions", decisions.size(),
            "scaleUpCount", scaleUpCount,
            "scaleDownCount", scaleDownCount,
            "averageHealthScore", decisions.stream()
                .mapToDouble(ScalingDecision::healthScoreBefore)
                .average().orElse(0)
        ));
    }
}
