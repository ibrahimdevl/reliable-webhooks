package dev.ibrahim.webhooks.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public class ProjectPrincipal implements OAuth2AuthenticatedPrincipal {

    private final UUID projectId;
    private final UUID apiKeyId;
    private final Map<String, Object> attributes;
    private final Collection<? extends GrantedAuthority> authorities;

    public ProjectPrincipal(
            UUID projectId,
            UUID apiKeyId,
            Collection<? extends GrantedAuthority> authorities
    ) {
        this.projectId = projectId;
        this.apiKeyId = apiKeyId;
        this.attributes = Map.of(
                "project_id", projectId.toString(),
                "api_key_id", apiKeyId.toString()
        );
        this.authorities = authorities;
    }

    public UUID projectId() {
        return projectId;
    }

    public UUID apiKeyId() {
        return apiKeyId;
    }

    @Override
    public Map<String, Object> getAttributes() {
        return attributes;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getName() {
        return projectId.toString();
    }
}
