package dev.ibrahim.webhooks.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;

import java.util.Collection;
import java.util.Map;

public class MetricsPrincipal implements OAuth2AuthenticatedPrincipal {

    private final Collection<? extends GrantedAuthority> authorities;

    public MetricsPrincipal(Collection<? extends GrantedAuthority> authorities) {
        this.authorities = authorities;
    }

    @Override
    public Map<String, Object> getAttributes() {
        return Map.of("subject", "metrics");
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getName() {
        return "metrics";
    }
}
