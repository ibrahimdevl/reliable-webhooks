package dev.ibrahim.webhooks.delivery;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookHttpClientTest {

    private final AtomicInteger responseStatus = new AtomicInteger(202);
    private final AtomicReference<String> requestMethod = new AtomicReference<>();
    private final AtomicReference<String> requestBody = new AtomicReference<>();
    private final AtomicReference<String> eventHeader = new AtomicReference<>();
    private final AtomicReference<String> signatureHeader = new AtomicReference<>();
    private final AtomicReference<String> timestampHeader = new AtomicReference<>();

    private HttpServer server;
    private WebhookHttpClient webhookHttpClient;
    private URI target;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/webhook", this::handleRequest);
        server.start();
        target = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/webhook");

        DeliveryProperties properties = new DeliveryProperties();
        properties.setResponseTimeout(Duration.ofSeconds(5));
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(client);
        requestFactory.setReadTimeout(properties.getResponseTimeout());
        RestClient restClient = RestClient.builder().requestFactory(requestFactory).build();
        webhookHttpClient = new WebhookHttpClient(restClient);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void sendsExactBodyAndContractHeaders() throws Exception {
        byte[] body = "{\"orderId\":\"ORD-123\"}".getBytes(StandardCharsets.UTF_8);
        ClaimedWebhookEvent claim = claim();
        WebhookSignature signature = new WebhookSignature("1700000000", "sha256=abc123");

        WebhookHttpResult result = webhookHttpClient.send(target, body, claim, signature);

        assertThat(result).isEqualTo(new WebhookHttpResult(202, true, false));
        assertThat(requestMethod).hasValue("POST");
        assertThat(requestBody).hasValue(new String(body, StandardCharsets.UTF_8));
        assertThat(eventHeader).hasValue("order.created");
        assertThat(signatureHeader).hasValue("sha256=abc123");
        assertThat(timestampHeader).hasValue("1700000000");
    }

    @ParameterizedTest
    @CsvSource({
            "400, false, false",
            "408, false, true",
            "429, false, true",
            "500, false, true",
            "503, false, true"
    })
    void classifiesResponseStatus(int status, boolean successful, boolean retryable) throws Exception {
        responseStatus.set(status);

        WebhookHttpResult result = webhookHttpClient.send(
                target,
                new byte[0],
                claim(),
                new WebhookSignature("1700000000", "sha256=abc123")
        );

        assertThat(result.statusCode()).isEqualTo(status);
        assertThat(result.successful()).isEqualTo(successful);
        assertThat(result.retryable()).isEqualTo(retryable);
    }

    private void handleRequest(HttpExchange exchange) throws IOException {
        requestMethod.set(exchange.getRequestMethod());
        requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        eventHeader.set(exchange.getRequestHeaders().getFirst("X-Webhook-Event"));
        signatureHeader.set(exchange.getRequestHeaders().getFirst("X-Webhook-Signature"));
        timestampHeader.set(exchange.getRequestHeaders().getFirst("X-Webhook-Timestamp"));
        exchange.sendResponseHeaders(responseStatus.get(), -1);
        exchange.close();
    }

    private ClaimedWebhookEvent claim() {
        UUID eventId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        return new ClaimedWebhookEvent(
                eventId,
                UUID.fromString("22222222-2222-2222-2222-222222222222"),
                "order.created",
                "{}",
                Instant.parse("2026-11-30T08:00:00Z"),
                1,
                UUID.fromString("33333333-3333-3333-3333-333333333333"),
                target.toString(),
                "c2VjcmV0LWtleQ",
                true
        );
    }
}
