package com.upc.pe.lifeline.casemanagement.application.internal.commandservices;

import com.upc.pe.lifeline.casemanagement.domain.exceptions.CaseConflictException;
import com.upc.pe.lifeline.casemanagement.infrastructure.persistence.jpa.entities.OutboxEvent;
import com.upc.pe.lifeline.casemanagement.infrastructure.persistence.jpa.repositories.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
public class OutboxRecoveryService {
    private static final Logger LOGGER = LoggerFactory.getLogger(OutboxRecoveryService.class);
    private final OutboxEventRepository events;

    public OutboxRecoveryService(OutboxEventRepository events) {
        this.events = events;
    }

    @Transactional
    public OutboxEvent retry(UUID id) {
        OutboxEvent event = events.findByIdForUpdate(id)
                .orElseThrow(() -> new NoSuchElementException("Outbox job not found"));
        if (!"FAILED".equals(event.getStatus())) {
            throw new CaseConflictException("Only a failed outbox job can be recovered");
        }
        LOGGER.info("Recovering outbox job {} after {} attempts; recovery {}", id,
                event.getAttempts(), event.getRecoveryCount() + 1);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        event.setStatus("PENDING");
        event.setAttempts(0);
        event.setNextAttemptAt(now);
        event.setRecoveryCount(event.getRecoveryCount() + 1);
        event.setLastRecoveredAt(now);
        return event;
    }
}
