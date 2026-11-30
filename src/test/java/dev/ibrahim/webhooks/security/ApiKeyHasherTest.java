package dev.ibrahim.webhooks.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyHasherTest {

    @Test
    void hashesDeterministicallyAndComparesKeys() {
        ApiSecurityProperties properties = new ApiSecurityProperties();
        properties.setPepper("test-pepper-that-is-at-least-32-characters");
        ApiKeyHasher hasher = new ApiKeyHasher(properties);

        byte[] first = hasher.hash("rwk_live_selector_secret");
        byte[] second = hasher.hash("rwk_live_selector_secret");

        assertThat(first).hasSize(32).containsExactly(second);
        assertThat(hasher.matches("rwk_live_selector_secret", first)).isTrue();
        assertThat(hasher.matches("rwk_live_selector_other", first)).isFalse();
    }

    @Test
    void differentPeppersProduceDifferentHashes() {
        ApiSecurityProperties firstProperties = new ApiSecurityProperties();
        firstProperties.setPepper("first-test-pepper-with-at-least-32-characters");
        ApiSecurityProperties secondProperties = new ApiSecurityProperties();
        secondProperties.setPepper("second-test-pepper-with-at-least-32-characters");

        byte[] first = new ApiKeyHasher(firstProperties).hash("credential");
        byte[] second = new ApiKeyHasher(secondProperties).hash("credential");

        assertThat(first).isNotEqualTo(second);
    }
}
