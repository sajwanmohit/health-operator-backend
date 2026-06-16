package com.k8s.healthoperator.adapter.in.web;

import com.k8s.healthoperator.application.port.out.PersistencePort;
import com.k8s.healthoperator.domain.model.Incident;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/incidents")
@RequiredArgsConstructor
public class IncidentController {

    private final PersistencePort persistencePort;

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PLATFORM_ENGINEER', 'DEVELOPER', 'READ_ONLY')")
    public ResponseEntity<List<Incident>> listIncidents(
            @RequestParam(required = false) String namespace) {
        return ResponseEntity.ok(persistencePort.findActiveIncidents(namespace));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PLATFORM_ENGINEER', 'DEVELOPER', 'READ_ONLY')")
    public ResponseEntity<Incident> getIncident(@PathVariable UUID id) {
        return persistencePort.findIncidentById(id)
            .map(ResponseEntity::ok)
            .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAnyRole('ADMIN', 'PLATFORM_ENGINEER')")
    public ResponseEntity<Map<String, Object>> getIncidentStats() {
        var incidents = persistencePort.findActiveIncidents(null);
        long critical = incidents.stream()
            .filter(i -> i.severity() == Incident.IncidentSeverity.CRITICAL).count();
        long high = incidents.stream()
            .filter(i -> i.severity() == Incident.IncidentSeverity.HIGH).count();
        return ResponseEntity.ok(Map.of(
            "total", incidents.size(),
            "critical", critical,
            "high", high,
            "resolved", incidents.stream()
                .filter(i -> i.status() == Incident.IncidentStatus.RESOLVED).count()
        ));
    }
}
