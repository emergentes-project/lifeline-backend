package com.upc.pe.lifeline.casemanagement.interfaces.rest.controllers;

import com.upc.pe.lifeline.casemanagement.infrastructure.persistence.jpa.entities.OutboxEvent;
import com.upc.pe.lifeline.casemanagement.infrastructure.persistence.jpa.repositories.OutboxEventRepository;
import com.upc.pe.lifeline.shared.domain.model.valueobjects.UserId;
import com.upc.pe.lifeline.shared.infrastructure.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:outbox_recovery;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa",
        "spring.datasource.password=", "spring.jpa.hibernate.ddl-auto=create-drop",
        "authorization.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cloudinary.enabled=false", "cloudinary.cloud-name=test", "cloudinary.api-key=test",
        "cloudinary.api-secret=test"
})
class OutboxRecoveryTest {
    @Autowired WebApplicationContext context;
    @Autowired OutboxEventRepository events;
    @Autowired JwtService jwt;
    MockMvc mvc;

    @BeforeEach void setup() {
        events.deleteAll();
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test void recoveryPreservesIdentityAndPayloadAndRejectsASecondRecovery() throws Exception {
        OutboxEvent failed = failed();
        String authorization = "Bearer " + jwt.generateServiceToken("outbox-operator");
        mvc.perform(get("/api/v1/internal/outbox/failed").header("Authorization", authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(failed.getId().toString()))
                .andExpect(jsonPath("$[0].payload").doesNotExist());
        mvc.perform(post("/api/v1/internal/outbox/{id}/retry", failed.getId())
                        .header("Authorization", authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.recoveryCount").value(1));
        OutboxEvent stored = events.findById(failed.getId()).orElseThrow();
        assertThat(stored.getPayload()).isEqualTo(failed.getPayload());
        assertThat(stored.getAggregateId()).isEqualTo(failed.getAggregateId());
        assertThat(stored.getAttempts()).isZero();
        assertThat(stored.getLastRecoveredAt()).isNotNull();
        assertThat(events.count()).isEqualTo(1);
        mvc.perform(post("/api/v1/internal/outbox/{id}/retry", failed.getId())
                        .header("Authorization", authorization))
                .andExpect(status().isConflict());
    }

    @Test void citizensAndAnonymousUsersCannotOperateRecovery() throws Exception {
        OutboxEvent failed = failed();
        mvc.perform(post("/api/v1/internal/outbox/{id}/retry", failed.getId()))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/internal/outbox/{id}/retry", failed.getId()).header("Authorization",
                        "Bearer " + jwt.generateToken(new UserId(UUID.randomUUID()), "CITIZEN")))
                .andExpect(status().isForbidden());
        assertThat(events.findById(failed.getId()).orElseThrow().getStatus()).isEqualTo("FAILED");
    }

    private OutboxEvent failed() {
        OutboxEvent event = new OutboxEvent(UUID.randomUUID(), "consultation.received", Map.of("jobId", "original"));
        event.setStatus("FAILED");
        event.setAttempts(5);
        event.setLastFailure("JmsException");
        return events.saveAndFlush(event);
    }
}
