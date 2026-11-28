package com.upc.pe.lifeline.casemanagement.interfaces.rest.controllers;

import com.upc.pe.lifeline.casemanagement.domain.services.ProcessCaseJobCommandService;
import com.upc.pe.lifeline.casemanagement.infrastructure.persistence.jpa.repositories.OutboxEventRepository;
import com.upc.pe.lifeline.shared.infrastructure.security.JwtService;
import com.upc.pe.lifeline.shared.domain.model.valueobjects.UserId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:consultation_tracking;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa",
        "spring.datasource.password=", "spring.jpa.hibernate.ddl-auto=create-drop",
        "authorization.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cloudinary.enabled=false", "cloudinary.cloud-name=test", "cloudinary.api-key=test",
        "cloudinary.api-secret=test"
})
@Transactional
class ConsultationTrackingTest {
    @Autowired WebApplicationContext context;
    @Autowired ObjectMapper json;
    @Autowired JwtService jwt;
    @Autowired OutboxEventRepository events;
    @Autowired ProcessCaseJobCommandService jobs;
    MockMvc mvc;

    @BeforeEach void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test void guestSeesReceptionThenAvailableCaseOnlyWithItsScopedCredential() throws Exception {
        var receipt = receive(null);
        String id = receipt.get("id").toString();
        String capability = receipt.get("guestAccessToken").toString();
        mvc.perform(get("/api/v1/consultation-submissions/{id}/tracking", id))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/consultation-submissions/{id}/tracking", id)
                .header("X-Consultation-Token", capability))
                .andExpect(status().isOk()).andExpect(jsonPath("$.caseId").isEmpty())
                .andExpect(jsonPath("$.patient").doesNotExist());
        UUID eventId = events.findAll().stream().filter(event -> event.getAggregateId().toString().equals(id))
                .findFirst().orElseThrow().getId();
        jobs.handle(eventId);
        jobs.handle(eventId);
        mvc.perform(get("/api/v1/consultation-submissions/{id}/tracking", id)
                .header("X-Consultation-Token", capability))
                .andExpect(status().isOk()).andExpect(jsonPath("$.caseStatus").value("AVAILABLE"))
                .andExpect(jsonPath("$.caseId").isNotEmpty());
        String other = receive(null).get("id").toString();
        mvc.perform(get("/api/v1/consultation-submissions/{id}/tracking", other)
                .header("X-Consultation-Token", capability)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/cases/me").header("Authorization", "Bearer " + capability))
                .andExpect(status().isUnauthorized());
    }

    @Test void citizenIdentityComesFromJwtAndAnotherCitizenCannotFollowIt() throws Exception {
        UUID owner = UUID.randomUUID();
        var receipt = receive(owner);
        String id = receipt.get("id").toString();
        mvc.perform(get("/api/v1/consultation-submissions/{id}/tracking", id)
                .header("Authorization", citizen(owner)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/consultation-submissions/{id}/tracking", id)
                .header("Authorization", citizen(UUID.randomUUID())))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/consultation-submissions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"mobileConsultationId\":\"" + UUID.randomUUID() + "\",\"citizenUserId\":\"" + owner
                        + "\",\"inputText\":\"help\",\"helpRequested\":true,\"consultationRecordedAt\":\"2026-11-27T18:00:00\",\"idempotencyKey\":\""
                        + UUID.randomUUID() + "\"}"))
                .andExpect(status().isForbidden());
    }

    private Map<?, ?> receive(UUID citizen) throws Exception {
        var request = post("/api/v1/consultation-submissions").contentType(MediaType.APPLICATION_JSON)
                .content("{\"mobileConsultationId\":\"" + UUID.randomUUID()
                        + "\",\"inputText\":\"help\",\"helpRequested\":true,\"consultationRecordedAt\":\"2026-11-27T18:00:00\",\"idempotencyKey\":\""
                        + UUID.randomUUID() + "\"}");
        if (citizen != null) request.header("Authorization", citizen(citizen));
        var result = mvc.perform(request).andExpect(status().isCreated()).andReturn();
        return json.readValue(result.getResponse().getContentAsString(), Map.class);
    }

    private String citizen(UUID id) { return "Bearer " + jwt.generateToken(new UserId(id), "CITIZEN"); }
}
