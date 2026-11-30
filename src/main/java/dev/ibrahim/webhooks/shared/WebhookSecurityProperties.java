package dev.ibrahim.webhooks.shared;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("webhooks.security")
public class WebhookSecurityProperties {

    private boolean allowPrivateTargets;

    public boolean isAllowPrivateTargets() {
        return allowPrivateTargets;
    }

    public void setAllowPrivateTargets(boolean allowPrivateTargets) {
        this.allowPrivateTargets = allowPrivateTargets;
    }
}
