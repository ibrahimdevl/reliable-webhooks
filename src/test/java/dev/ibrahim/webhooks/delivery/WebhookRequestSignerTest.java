package dev.ibrahim.webhooks.delivery;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebhookRequestSignerTest {

    private final WebhookRequestSigner signer = new WebhookRequestSigner();

    @Test
    void signsTimestampAndExactBodyUsingKnownVector() {
        byte[] body = "{\"test\":true}".getBytes(StandardCharsets.UTF_8);

        WebhookSignature signature = signer.sign(
                body,
                "c2VjcmV0LWtleQ",
                Instant.ofEpochSecond(1_700_000_000L)
        );

        assertThat(signature.timestamp()).isEqualTo("1700000000");
        assertThat(signature.value()).isEqualTo(
                "sha256=6bc96cf97503d877d83df898f5f365cc72f530507f3c046f1a1ba9ace3e390bc"
        );
    }

    @Test
    void ignoresSubsecondTimestampPrecision() {
        byte[] body = "{\"test\":true}".getBytes(StandardCharsets.UTF_8);

        WebhookSignature first = signer.sign(
                body,
                "c2VjcmV0LWtleQ",
                Instant.ofEpochSecond(1_700_000_000L)
        );
        WebhookSignature second = signer.sign(
                body,
                "c2VjcmV0LWtleQ",
                Instant.ofEpochSecond(1_700_000_000L, 999_999_999)
        );

        assertThat(second).isEqualTo(first);
    }

    @Test
    void changesSignatureWhenBodyChanges() {
        Instant timestamp = Instant.ofEpochSecond(1_700_000_000L);

        WebhookSignature first = signer.sign(
                "{\"value\":1}".getBytes(StandardCharsets.UTF_8),
                "c2VjcmV0LWtleQ",
                timestamp
        );
        WebhookSignature second = signer.sign(
                "{\"value\":2}".getBytes(StandardCharsets.UTF_8),
                "c2VjcmV0LWtleQ",
                timestamp
        );

        assertThat(second.value()).isNotEqualTo(first.value());
    }

    @Test
    void wrapsMalformedSecrets() {
        assertThatThrownBy(() -> signer.sign(new byte[0], "%%%", Instant.EPOCH))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Could not sign webhook request")
                .hasCauseInstanceOf(IllegalArgumentException.class);
    }
}
