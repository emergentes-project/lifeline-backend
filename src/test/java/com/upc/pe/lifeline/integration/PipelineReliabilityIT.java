package com.upc.pe.lifeline.integration;

import com.upc.pe.lifeline.shared.infrastructure.security.JwtService;
import jakarta.jms.DeliveryMode;
import jakarta.jms.JMSException;
import jakarta.jms.TextMessage;
import org.apache.activemq.artemis.jms.client.ActiveMQConnectionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.sql.*;
import java.time.Duration;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.*;

/** Opt-in, isolated infrastructure test. Its endpoints/DB are deliberately fixed to loopback. */
@EnabledIfSystemProperty(named = "lifeline.e2e", matches = "true")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PipelineReliabilityIT {
    static final String PASSWORD = "local-e2e-only";
    static final Path ROOT = Path.of("integration").toAbsolutePath().normalize();
    static final ObjectMapper JSON = new ObjectMapper();
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    static final String API = "http://127.0.0.1:18080";
    static final String SERVICE = new JwtService("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "lifeline",
            Duration.ofHours(1)).generateServiceToken("lifeline-worker");
    static final String BROKER = "tcp://localhost:62617?sslEnabled=true&verifyHost=true&initialConnectAttempts=1&reconnectAttempts=0&callTimeout=3000";

    @BeforeAll static void ready() throws Exception {
        compose("up", "-d", "worker");
        System.setProperty("javax.net.ssl.trustStore", ROOT.resolve(".state/trust.p12").toString());
        System.setProperty("javax.net.ssl.trustStorePassword", "1".repeat(64));
        System.setProperty("javax.net.ssl.trustStoreType", "PKCS12");
        await(() -> {
            try { return request("GET", "/api/v1/roles", null, null).statusCode() == 200; }
            catch (Exception exception) { return false; }
        });
        await(() -> {
            try (var factory = broker(); var context = factory.createContext()) { return true; }
            catch (Exception exception) { return false; }
        });
        try (var db = database(); var sql = db.createStatement()) {
            for (String name : List.of("20261127_outbox_recovery.sql")) {
                sql.execute(Files.readString(Path.of("database/manual").resolve(name)));
            }
        }
    }

    @Test @Order(1) void duplicatesAcrossHttpJmsAndWorkerHaveOneBusinessEffect() throws Exception {
        String body = body();
        var created = request("POST", "/api/v1/consultation-submissions", body, null);
        assertThat(created.statusCode()).isEqualTo(201);
        Map<?, ?> receipt = JSON.readValue(created.body(), Map.class);
        UUID id = UUID.fromString(receipt.get("id").toString());
        var replay = request("POST", "/api/v1/consultation-submissions", body, null);
        assertThat(replay.statusCode()).isEqualTo(200);
        assertThat(JSON.readValue(replay.body(), Map.class).get("id")).isEqualTo(id.toString());
        await(() -> count("select count(*) from cases where consultation_id = ?", id) == 1);
        UUID job = job(id);
        Map<?, ?> sent = JSON.readValue(body, Map.class);
        String event = JSON.writeValueAsString(Map.of("jobId", job.toString(), "aggregateId", id.toString(),
                "eventType", "consultation.received", "idempotencyKey", sent.get("idempotencyKey")));
        try (var factory = broker(); var context = factory.createContext()) {
            var producer = context.createProducer().setDeliveryMode(DeliveryMode.PERSISTENT);
            producer.send(context.createQueue("lifeline.case.jobs"), event);
            producer.send(context.createQueue("lifeline.case.jobs"), event);
        }
        assertThat(request("POST", "/api/v1/internal/case-jobs/" + job, "", SERVICE).statusCode()).isEqualTo(200);
        assertThat(request("POST", "/api/v1/internal/case-jobs/" + job, "", SERVICE).statusCode()).isEqualTo(200);
        Thread.sleep(2000);
        assertThat(count("select count(*) from cases where consultation_id = ?", id)).isEqualTo(1);
        assertThat(count("select count(*) from outbox_events where aggregate_id = ?", id)).isEqualTo(1);
        var changed = request("POST", "/api/v1/consultation-submissions", body.replace("Synthetic E2E", "Changed E2E"), null);
        assertThat(changed.statusCode()).isEqualTo(409);
        System.out.println("E2E duplicate HTTP/JMS/worker verified for synthetic consultation " + id);
    }

    @Test @Order(2) void durableJobSurvivesContainerRecreationBeforeConsumption() throws Exception {
        compose("stop", "worker");
        try {
            var receipt = JSON.readValue(request("POST", "/api/v1/consultation-submissions", body(), null).body(), Map.class);
            UUID id = UUID.fromString(receipt.get("id").toString());
            await(() -> count("select count(*) from outbox_events where aggregate_id = ? and status='PUBLISHED'", id) == 1);
            assertThat(contains(id)).isTrue();
            compose("up", "-d", "--force-recreate", "broker");
            await(() -> contains(id));
            assertThat(count("select count(*) from cases where consultation_id = ?", id)).isZero();
            compose("start", "worker");
            await(() -> count("select count(*) from cases where consultation_id = ?", id) == 1);
            System.out.println("E2E durable message survived broker recreation: " + id);
        } finally { compose("start", "worker"); }
    }

    @Test @Order(3) void exhaustedOutboxCanBeRecoveredWithoutChangingItsIdentity() throws Exception {
        compose("stop", "broker");
        UUID id;
        try {
            var receipt = JSON.readValue(request("POST", "/api/v1/consultation-submissions", body(), null).body(), Map.class);
            id = UUID.fromString(receipt.get("id").toString());
            await(() -> count("select count(*) from outbox_events where aggregate_id = ? and status='FAILED'", id) == 1);
        } finally { compose("start", "broker"); }
        await(() -> {
            try (var factory = broker(); var context = factory.createContext()) { return true; }
            catch (Exception exception) { return false; }
        });
        UUID job = job(id);
        assertThat(request("POST", "/api/v1/internal/outbox/" + job + "/retry", "", SERVICE).statusCode()).isEqualTo(200);
        await(() -> count("select count(*) from cases where consultation_id = ?", id) == 1);
        assertThat(count("select count(*) from outbox_events where aggregate_id = ? and recovery_count=1", id)).isEqualTo(1);
        System.out.println("E2E failed outbox recovered with original job ID " + job);
    }

    @Test @Order(4) void tlsRejectsAHostnameNotCoveredByTheTrustedCertificate() throws Exception {
        try (var factory = broker(); var connection = factory.createConnection()) { connection.start(); }
        assertThatThrownBy(() -> {
            try (var factory = new ActiveMQConnectionFactory(BROKER.replace("localhost", "127.0.0.1"), "lifeline_e2e", PASSWORD);
                 var connection = factory.createConnection()) { connection.start(); }
        }).isInstanceOf(JMSException.class);
    }

    static ActiveMQConnectionFactory broker() { return new ActiveMQConnectionFactory(BROKER, "lifeline_e2e", PASSWORD); }
    @Test @Order(5) void twoBackendInstancesReceiveConcurrentReplaysWithoutDuplicateOutboxOrCases() throws Exception {
        compose("up", "-d", "backend2");
        await(() -> {
            try { return requestAt("http://127.0.0.1:18081", "GET", "/api/v1/roles", null, null).statusCode() == 200; }
            catch (Exception exception) { return false; }
        });
        String body = body();
        List<CompletableFuture<HttpResponse<String>>> calls = new ArrayList<>();
        for (int index = 0; index < 6; index++) {
            String base = index % 2 == 0 ? API : "http://127.0.0.1:18081";
            calls.add(CompletableFuture.supplyAsync(() -> {
                try { return requestAt(base, "POST", "/api/v1/consultation-submissions", body, null); }
                catch (Exception exception) { throw new IllegalStateException(exception); }
            }));
        }
        List<HttpResponse<String>> responses = calls.stream().map(CompletableFuture::join).toList();
        assertThat(responses.stream().filter(response -> response.statusCode() == 201).count()).isEqualTo(1);
        assertThat(responses.stream().filter(response -> response.statusCode() == 200).count()).isEqualTo(5);
        UUID id = UUID.fromString(JSON.readValue(responses.getFirst().body(), Map.class).get("id").toString());
        await(() -> count("select count(*) from cases where consultation_id=?", id) == 1);
        assertThat(count("select count(*) from outbox_events where aggregate_id=?", id)).isEqualTo(1);
        System.out.println("E2E concurrent reception and publication on two backend instances verified: " + id);
    }

    @Test @Order(6) void workerLeavesJobsQueuedWhileItsBackendIsStopped() throws Exception {
        compose("stop", "backend");
        try {
            Thread.sleep(4000);
            var receipt = JSON.readValue(requestAt("http://127.0.0.1:18081", "POST", "/api/v1/consultation-submissions", body(), null).body(), Map.class);
            UUID id = UUID.fromString(receipt.get("id").toString());
            await(() -> count("select count(*) from outbox_events where aggregate_id=? and status='PUBLISHED'", id) == 1);
            Thread.sleep(5000);
            assertThat(contains(id)).isTrue();
            assertThat(count("select count(*) from cases where consultation_id=?", id)).isZero();
            compose("start", "backend");
            await(() -> count("select count(*) from cases where consultation_id=?", id) == 1);
            System.out.println("E2E pending job survived backend outage without exhausting delivery attempts: " + id);
        } finally { compose("start", "backend"); }
    }

    static java.sql.Connection database() throws SQLException { return DriverManager.getConnection(
            "jdbc:postgresql://127.0.0.1:25432/lifeline_e2e", "lifeline_e2e", PASSWORD); }
    static long count(String query, UUID id) {
        try (var db = database(); var sql = db.prepareStatement(query)) {
            sql.setObject(1, id);
            try (var rows = sql.executeQuery()) { rows.next(); return rows.getLong(1); }
        } catch (SQLException exception) { throw new IllegalStateException(exception); }
    }
    static UUID job(UUID id) throws Exception {
        try (var db = database(); var sql = db.prepareStatement("select id from outbox_events where aggregate_id=?")) {
            sql.setObject(1, id);
            try (var rows = sql.executeQuery()) { assertThat(rows.next()).isTrue(); return rows.getObject(1, UUID.class); }
        }
    }
    static boolean contains(UUID id) {
        try (var factory = broker(); var context = factory.createContext();
             var browser = context.createBrowser(context.createQueue("lifeline.case.jobs"))) {
            var messages = browser.getEnumeration();
            while (messages.hasMoreElements()) {
                if (messages.nextElement() instanceof TextMessage message && message.getText().contains(id.toString())) return true;
            }
            return false;
        } catch (Exception exception) { return false; }
    }
    static String body() { return JSON.writeValueAsString(Map.of("mobileConsultationId", UUID.randomUUID().toString(),
            "idempotencyKey", UUID.randomUUID().toString(), "inputText", "Synthetic E2E", "helpRequested", true,
            "consultationRecordedAt", "2026-11-27T19:00:00")); }
    static HttpResponse<String> request(String method, String path, String body, String token) throws Exception {
        return requestAt(API, method, path, body, token);
    }
    static HttpResponse<String> requestAt(String base, String method, String path, String body, String token) throws Exception {
        if (!base.equals(API) && !base.equals("http://127.0.0.1:18081")) throw new IllegalArgumentException("Not an isolated fixture URL");
        var request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json");
        if (token != null) request.header("Authorization", "Bearer " + token);
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
    static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + Duration.ofMinutes(3).toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) return;
            Thread.sleep(1000);
        }
        fail("Isolated E2E condition did not become true within three minutes");
    }
    static void compose(String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of("docker", "compose", "-p", "lifeline-rel-e2e", "-f", ROOT.resolve("compose.yml").toString()));
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor()).as(output).isZero();
    }
}
