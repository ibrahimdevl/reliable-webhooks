package dev.ibrahim.webhooks.security;

import dev.ibrahim.webhooks.observability.AuthenticationTelemetry;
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
    private static final List<SimpleGrantedAuthority> METRICS_AUTHORITIES =
            List.of(new SimpleGrantedAuthority("ROLE_METRICS"));
    private static final List<SimpleGrantedAuthority> PROJECT_AUTHORITIES =
            List.of(new SimpleGrantedAuthority("ROLE_PROJECT"));

    private final ApiSecurityProperties properties;
    private final ApiKeyCodec codec;
    private final ApiKeyHasher hasher;
    private final ProjectApiKeyRepository repository;
    private final AuthenticationTelemetry telemetry;

    public ApiKeyOpaqueTokenIntrospector(
            ApiSecurityProperties properties,
            ApiKeyCodec codec,
            ApiKeyHasher hasher,
            ProjectApiKeyRepository repository,
            AuthenticationTelemetry telemetry
    ) {
        this.properties = properties;
        this.codec = codec;
        this.hasher = hasher;
        this.repository = repository;
        this.telemetry = telemetry;
    }

    @Override
    public OAuth2AuthenticatedPrincipal introspect(String token) {
        if (matchesConfiguredToken(token, properties.getAdminToken())) {
            telemetry.record("admin", "success");
            return new AdminPrincipal(ADMIN_AUTHORITIES);
        }
        if (matchesConfiguredToken(token, properties.getMetricsToken())) {
            telemetry.record("metrics", "success");
            return new MetricsPrincipal(METRICS_AUTHORITIES);
        }

        ApiKeyCodec.ParsedApiKey parsed;
        try {
            parsed = codec.parse(token);
        } catch (IllegalArgumentException exception) {
            telemetry.record("malformed", "failure");
            throw invalidToken();
        }

        ProjectApiKey apiKey = repository.findByLookupIdAndRevokedAtIsNull(parsed.lookupId())
                .orElse(null);
        if (apiKey == null || !hasher.matches(parsed.token(), apiKey.getKeyHash())) {
            telemetry.record("api_key", "failure");
            throw invalidToken();
        }
        telemetry.record("api_key", "success");
        return new ProjectPrincipal(apiKey.getProjectId(), apiKey.getId(), PROJECT_AUTHORITIES);
    }

    private boolean matchesConfiguredToken(String token, String configured) {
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
