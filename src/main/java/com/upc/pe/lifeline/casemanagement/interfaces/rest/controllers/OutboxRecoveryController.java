package com.upc.pe.lifeline.casemanagement.interfaces.rest.controllers;

import com.upc.pe.lifeline.casemanagement.application.internal.commandservices.OutboxRecoveryService;
import com.upc.pe.lifeline.casemanagement.infrastructure.persistence.jpa.entities.OutboxEvent;
import com.upc.pe.lifeline.casemanagement.infrastructure.persistence.jpa.repositories.OutboxEventRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** Service-authenticated operational API; never returns message payloads or patient details. */
@RestController
@RequestMapping("/api/v1/internal/outbox")
public class OutboxRecoveryController {
    private final OutboxEventRepository events;
    private final OutboxRecoveryService recovery;

    public OutboxRecoveryController(OutboxEventRepository events, OutboxRecoveryService recovery) {
        this.events = events;
        this.recovery = recovery;
    }

    @GetMapping("/failed")
    public List<JobResource> failed(@RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("Page must be nonnegative and size between 1 and 100");
        }
        return events.findByStatusOrderByUpdatedAtDesc("FAILED", PageRequest.of(page, size))
                .stream().map(JobResource::from).toList();
    }

    @PostMapping("/{id}/retry")
    public JobResource retry(@PathVariable UUID id) {
        return JobResource.from(recovery.retry(id));
    }

    public record JobResource(UUID id, UUID aggregateId, String status, int attempts, String lastFailure,
                              int recoveryCount, LocalDateTime lastRecoveredAt) {
        static JobResource from(OutboxEvent event) {
            return new JobResource(event.getId(), event.getAggregateId(), event.getStatus(), event.getAttempts(),
                    event.getLastFailure(), event.getRecoveryCount(), event.getLastRecoveredAt());
        }
    }
}
