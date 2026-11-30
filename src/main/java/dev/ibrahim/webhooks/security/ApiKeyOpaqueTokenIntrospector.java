package dev.ibrahim.webhooks.security;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

@Component
public class ApiKeyOpaqueTokenIntrospector implements OpaqueTokenIntrospector {

    private static final List<SimpleGrantedAuthority> ADMIN_AUTHORITIES =
            List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
    private static final List<SimpleGrantedAuthority> PROJECT_AUTHORITIES =
            List.of(new SimpleGrantedAuthority("ROLE_PROJECT"));

    private final ApiSecurityProperties properties;
    private final ApiKeyCodec codec;
    private final ApiKeyHasher hasher;
    private final ProjectApiKeyRepository repository;

    public ApiKeyOpaqueTokenIntrospector(
            ApiSecurityProperties properties,
            ApiKeyCodec codec,
            ApiKeyHasher hasher,
            ProjectApiKeyRepository repository
    ) {
        this.properties = properties;
        this.codec = codec;
        this.hasher = hasher;
        this.repository = repository;
    }

    @Override
    public OAuth2AuthenticatedPrincipal introspect(String token) {
        if (isAdminToken(token)) {
            return new AdminPrincipal(ADMIN_AUTHORITIES);
        }

        ApiKeyCodec.ParsedApiKey parsed;
        try {
            parsed = codec.parse(token);
        } catch (IllegalArgumentException exception) {
            throw invalidToken();
        }

        ProjectApiKey apiKey = repository.findByLookupIdAndRevokedAtIsNull(parsed.lookupId())
                .orElseThrow(this::invalidToken);
        if (!hasher.matches(parsed.token(), apiKey.getKeyHash())) {
            throw invalidToken();
        }
        return new ProjectPrincipal(apiKey.getProjectId(), apiKey.getId(), PROJECT_AUTHORITIES);
    }

    private boolean isAdminToken(String token) {
        String configured = properties.getAdminToken();
        if (configured == null || configured.isEmpty()) {
            return false;
        }
        return MessageDigest.isEqual(
                token.getBytes(StandardCharsets.UTF_8),
                configured.getBytes(StandardCharsets.UTF_8)
        );
    }

    private BadOpaqueTokenException invalidToken() {
        return new BadOpaqueTokenException("Invalid bearer token");
    }
}
