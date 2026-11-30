package dev.ibrahim.webhooks.security;

import dev.ibrahim.webhooks.endpoint.WebhookEndpointService;
import dev.ibrahim.webhooks.endpoint.dto.CreateWebhookEndpointRequest;
import dev.ibrahim.webhooks.endpoint.dto.WebhookEndpointResponse;
import dev.ibrahim.webhooks.event.EventPublishResult;
import dev.ibrahim.webhooks.event.WebhookEventService;
import dev.ibrahim.webhooks.event.dto.PublishWebhookEventRequest;
import dev.ibrahim.webhooks.project.ProjectService;
import dev.ibrahim.webhooks.project.dto.CreateProjectRequest;
import dev.ibrahim.webhooks.project.dto.ProjectProvisioningResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "webhooks.delivery.enabled=false",
        "webhooks.api-security.pepper=test-pepper-that-is-at-least-32-characters",
        "webhooks.api-security.admin-token=test-admin-token-that-is-at-least-32-characters",
        "webhooks.api-security.metrics-token=test-metrics-token-that-is-at-least-32-characters"
})
@AutoConfigureMockMvc
@AutoConfigureMetrics
@Testcontainers(disabledWithoutDocker = true)
class ApiSecurityIntegrationTest {

    private static final String ADMIN_TOKEN = "test-admin-token-that-is-at-least-32-characters";
    private static final String METRICS_TOKEN = "test-metrics-token-that-is-at-least-32-characters";

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private WebhookEndpointService endpointService;

    @Autowired
    private WebhookEventService eventService;

    @Autowired
    private ApiKeyCodec apiKeyCodec;

    @Autowired
    private JdbcClient jdbcClient;

    @AfterEach
    void cleanDatabase() {
        jdbcClient.sql("DELETE FROM webhook_delivery_attempts").update();
        jdbcClient.sql("DELETE FROM webhook_events").update();
        jdbcClient.sql("DELETE FROM webhook_endpoints").update();
        jdbcClient.sql("DELETE FROM project_api_keys").update();
        jdbcClient.sql("""
                        DELETE FROM projects
                        WHERE id <> '00000000-0000-0000-0000-000000000001'
                        """).update();
    }

    @Test
    void rejectsMissingAndUnknownBearerTokens() throws Exception {
        UUID eventId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/events/{eventId}", eventId))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer realm=\"reliable-webhooks\""));

        mockMvc.perform(get("/api/v1/events/{eventId}", eventId)
                        .header("Authorization", "Bearer " + apiKeyCodec.generate().token()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(
                        "Authentication is required or the bearer token is invalid"
                ));
    }

    @Test
    void adminProvisionsProjectAndOneTimeApiKey() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/projects")
                        .header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Payments",
                                  "apiKeyName": "Production"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.projectName").value("Payments"))
                .andExpect(jsonPath("$.apiKey").value(org.hamcrest.Matchers.startsWith("rwk_live_")))
                .andReturn();

        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        String apiKey = response.get("apiKey").asText();
        mockMvc.perform(post("/api/v1/endpoints")
                        .header("Authorization", "Bearer " + apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Receiver",
                                  "targetUrl": "https://8.8.8.8/webhook"
                                }
                                """))
                .andExpect(status().isCreated());

        assertThat(jdbcClient.sql("SELECT octet_length(key_hash) FROM project_api_keys")
                .query(Integer.class)
                .single()).isEqualTo(32);
    }

    @Test
    void publishesIdempotentlyAndRejectsConflictingReuse() throws Exception {
        ProjectProvisioningResponse project = createProject("Orders");
        WebhookEndpointResponse endpoint = createEndpoint(project.projectId());
        String requestBody = eventRequest(endpoint.id(), "ORD-123");

        MvcResult first = publish(project.apiKey(), "order-request-123", requestBody, false);
        MvcResult replay = publish(project.apiKey(), "order-request-123", requestBody, true);

        String firstId = objectMapper.readTree(first.getResponse().getContentAsString()).get("id").asText();
        String replayId = objectMapper.readTree(replay.getResponse().getContentAsString()).get("id").asText();
        assertThat(replayId).isEqualTo(firstId);
        assertThat(eventCount(project.projectId())).isEqualTo(1);

        mockMvc.perform(post("/api/v1/events")
                        .header("Authorization", "Bearer " + project.apiKey())
                        .header("Idempotency-Key", "order-request-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest(endpoint.id(), "ORD-999")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(
                        "Idempotency-Key was already used with a different request"
                ));
        assertThat(eventCount(project.projectId())).isEqualTo(1);
    }

    @Test
    void hidesResourcesOwnedByAnotherProject() throws Exception {
        ProjectProvisioningResponse firstProject = createProject("First");
        ProjectProvisioningResponse secondProject = createProject("Second");
        WebhookEndpointResponse endpoint = createEndpoint(firstProject.projectId());
        EventPublishResult published = eventService.publish(
                firstProject.projectId(),
                "first-project-event",
                new PublishWebhookEventRequest(
                        endpoint.id(),
                        "order.created",
                        Map.of("orderId", "ORD-123")
                )
        );

        mockMvc.perform(post("/api/v1/events")
                        .header("Authorization", "Bearer " + secondProject.apiKey())
                        .header("Idempotency-Key", "cross-project")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(eventRequest(endpoint.id(), "ORD-123")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/events/{eventId}", published.event().id())
                        .header("Authorization", "Bearer " + secondProject.apiKey()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/events/{eventId}/deliveries", published.event().id())
                        .header("Authorization", "Bearer " + secondProject.apiKey()))
                .andExpect(status().isNotFound());
    }

    @Test
    void concurrentIdenticalRequestsCreateOneEvent() throws Exception {
        ProjectProvisioningResponse project = createProject("Concurrent");
        WebhookEndpointResponse endpoint = createEndpoint(project.projectId());
        PublishWebhookEventRequest request = new PublishWebhookEventRequest(
                endpoint.id(),
                "order.created",
                Map.of("orderId", "ORD-123")
        );
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<EventPublishResult> first = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return eventService.publish(project.projectId(), "concurrent-key", request);
            });
            Future<EventPublishResult> second = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return eventService.publish(project.projectId(), "concurrent-key", request);
            });

            EventPublishResult firstResult = first.get(15, TimeUnit.SECONDS);
            EventPublishResult secondResult = second.get(15, TimeUnit.SECONDS);

            assertThat(firstResult.event().id()).isEqualTo(secondResult.event().id());
            assertThat(firstResult.replayed()).isNotEqualTo(secondResult.replayed());
            assertThat(eventCount(project.projectId())).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void exposesPublicHealthSecuredMetricsAndBearerSchemeDocumentation() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isUnauthorized());
        MvcResult metrics = mockMvc.perform(get("/actuator/prometheus")
                        .header("Authorization", "Bearer " + METRICS_TOKEN))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(metrics.getResponse().getContentAsString())
                .contains("webhooks_authentication_attempts_total");
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"));
    }

    private ProjectProvisioningResponse createProject(String name) {
        return projectService.create(new CreateProjectRequest(name, "Test key"));
    }

    private WebhookEndpointResponse createEndpoint(UUID projectId) {
        return endpointService.create(
                projectId,
                new CreateWebhookEndpointRequest("Receiver", "https://8.8.8.8/webhook")
        );
    }

    private MvcResult publish(
            String apiKey,
            String idempotencyKey,
            String requestBody,
            boolean replayed
    ) throws Exception {
        return mockMvc.perform(post("/api/v1/events")
                        .header("Authorization", "Bearer " + apiKey)
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Idempotency-Replayed", Boolean.toString(replayed)))
                .andReturn();
    }

    private String eventRequest(UUID endpointId, String orderId) {
        return """
                {
                  "endpointId": "%s",
                  "eventType": "order.created",
                  "payload": {
                    "orderId": "%s"
                  }
                }
                """.formatted(endpointId, orderId);
    }

    private int eventCount(UUID projectId) {
        return jdbcClient.sql("SELECT COUNT(*) FROM webhook_events WHERE project_id = :projectId")
                .param("projectId", projectId)
                .query(Integer.class)
                .single();
    }
}
