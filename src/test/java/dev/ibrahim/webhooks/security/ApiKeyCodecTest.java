package dev.ibrahim.webhooks.security;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiKeyCodecTest {

    private final ApiKeyCodec codec = new ApiKeyCodec();

    @Test
    void generatesParseableKeysWithUniqueSelectors() {
        Set<String> lookupIds = new HashSet<>();

        for (int index = 0; index < 100; index++) {
            ApiKeyCodec.GeneratedApiKey generated = codec.generate();
            ApiKeyCodec.ParsedApiKey parsed = codec.parse(generated.token());

            assertThat(generated.token()).startsWith("rwk_live_");
            assertThat(parsed.lookupId()).isEqualTo(generated.lookupId());
            assertThat(parsed.token()).isEqualTo(generated.token());
            lookupIds.add(generated.lookupId());
        }

        assertThat(lookupIds).hasSize(100);
    }

    @Test
    void rejectsMalformedKeysWithoutEchoingCredential() {
        String malformed = "rwk_live_not-a-valid-selector_secret";

        assertThatThrownBy(() -> codec.parse(malformed))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid API key")
                .hasMessageNotContaining(malformed);
    }

    @Test
    void rejectsPaddingAndUnexpectedPrefix() {
        ApiKeyCodec.GeneratedApiKey generated = codec.generate();

        assertThatThrownBy(() -> codec.parse(generated.token() + "="))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> codec.parse(generated.token().replaceFirst("rwk", "other")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
