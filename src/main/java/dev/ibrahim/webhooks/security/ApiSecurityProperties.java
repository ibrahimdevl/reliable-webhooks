package dev.ibrahim.webhooks.security;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("webhooks.api-security")
public class ApiSecurityProperties {

    @NotBlank
    @Size(min = 32)
    private String pepper;

    private String adminToken = "";

    private String metricsToken = "";

    public String getPepper() {
        return pepper;
    }

    public void setPepper(String pepper) {
        this.pepper = pepper;
    }

    public String getAdminToken() {
        return adminToken;
    }

    public void setAdminToken(String adminToken) {
        this.adminToken = adminToken;
    }

    public String getMetricsToken() {
        return metricsToken;
    }

    public void setMetricsToken(String metricsToken) {
        this.metricsToken = metricsToken;
    }

    @AssertTrue(message = "admin-token must be empty or contain at least 32 characters")
    public boolean isAdminTokenStrongEnough() {
        return adminToken == null || adminToken.isEmpty() || adminToken.length() >= 32;
    }

    @AssertTrue(message = "metrics-token must be empty or contain at least 32 characters")
    public boolean isMetricsTokenStrongEnough() {
        return metricsToken == null || metricsToken.isEmpty() || metricsToken.length() >= 32;
    }
}
