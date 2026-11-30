package dev.ibrahim.webhooks.endpoint;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "webhook_endpoints")
public class WebhookEndpoint {

    @Id
    private UUID id;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "target_url", nullable = false, length = 2048)
    private String targetUrl;

    @Column(name = "signing_secret", nullable = false, length = 128)
    private String signingSecret;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected WebhookEndpoint() {
    }

    private WebhookEndpoint(
            UUID id,
            UUID projectId,
            String name,
            String targetUrl,
            String signingSecret,
            Instant createdAt
    ) {
        this.id = id;
        this.projectId = projectId;
        this.name = name;
        this.targetUrl = targetUrl;
        this.signingSecret = signingSecret;
        this.active = true;
        this.createdAt = createdAt;
    }

    public static WebhookEndpoint create(
            UUID projectId,
            String name,
            String targetUrl,
            String signingSecret
    ) {
        return new WebhookEndpoint(
                UUID.randomUUID(),
                projectId,
                name,
                targetUrl,
                signingSecret,
                Instant.now()
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public String getName() {
        return name;
    }

    public String getTargetUrl() {
        return targetUrl;
    }

    public String getSigningSecret() {
        return signingSecret;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
