package dev.ibrahim.webhooks.security;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ProjectApiKeyRepository extends JpaRepository<ProjectApiKey, UUID> {

    Optional<ProjectApiKey> findByLookupIdAndRevokedAtIsNull(String lookupId);
}
