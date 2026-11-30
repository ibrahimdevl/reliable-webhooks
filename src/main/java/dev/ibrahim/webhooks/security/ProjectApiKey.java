package dev.ibrahim.webhooks.security;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

@Entity
@Table(name = "project_api_keys")
public class ProjectApiKey {

    @Id
    private UUID id;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "lookup_id", nullable = false, unique = true, length = 32)
    private String lookupId;

    @Column(name = "key_hash", nullable = false)
    private byte[] keyHash;

    @Column(name = "hash_version", nullable = false)
    private short hashVersion;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    protected ProjectApiKey() {
    }

    private ProjectApiKey(
            UUID id,
            UUID projectId,
            String lookupId,
            byte[] keyHash,
            String name,
            Instant createdAt
    ) {
        this.id = id;
        this.projectId = projectId;
        this.lookupId = lookupId;
        this.keyHash = Arrays.copyOf(keyHash, keyHash.length);
        this.hashVersion = 1;
        this.name = name;
        this.createdAt = createdAt;
    }

    public static ProjectApiKey create(
            UUID projectId,
            String lookupId,
            byte[] keyHash,
            String name
    ) {
        return new ProjectApiKey(
                UUID.randomUUID(),
                projectId,
                lookupId,
                keyHash,
                name,
                Instant.now()
        );
    }

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public byte[] getKeyHash() {
        return Arrays.copyOf(keyHash, keyHash.length);
    }
}
