package dev.ibrahim.webhooks.security;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;

@Component
public class ApiKeyCodec {

    private static final String PREFIX = "rwk_live";
    private static final int LOOKUP_BYTES = 16;
    private static final int LOOKUP_CHARACTERS = 22;
    private static final int SECRET_BYTES = 32;
    private static final int SECRET_CHARACTERS = 43;
    private static final int MAXIMUM_TOKEN_LENGTH = 128;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public GeneratedApiKey generate() {
        String lookupId = randomPart(LOOKUP_BYTES);
        String secret = randomPart(SECRET_BYTES);
        return new GeneratedApiKey(PREFIX + "_" + lookupId + "_" + secret, lookupId);
    }

    public ParsedApiKey parse(String token) {
        String prefix = PREFIX + "_";
        int separatorIndex = prefix.length() + LOOKUP_CHARACTERS;
        int expectedLength = separatorIndex + 1 + SECRET_CHARACTERS;
        if (token == null
                || token.length() > MAXIMUM_TOKEN_LENGTH
                || token.length() != expectedLength
                || !token.startsWith(prefix)
                || token.charAt(separatorIndex) != '_') {
            throw invalidKey();
        }
        String lookupId = token.substring(prefix.length(), separatorIndex);
        String secret = token.substring(separatorIndex + 1);
        validatePart(lookupId, LOOKUP_BYTES);
        validatePart(secret, SECRET_BYTES);
        return new ParsedApiKey(lookupId, token);
    }

    private void validatePart(String encoded, int expectedBytes) {
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(encoded);
            String canonical = Base64.getUrlEncoder().withoutPadding().encodeToString(decoded);
            if (decoded.length != expectedBytes || !canonical.equals(encoded)) {
                throw invalidKey();
            }
        } catch (IllegalArgumentException exception) {
            throw invalidKey();
        }
    }

    private String randomPart(int bytes) {
        byte[] value = new byte[bytes];
        SECURE_RANDOM.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private IllegalArgumentException invalidKey() {
        return new IllegalArgumentException("Invalid API key");
    }

    public record GeneratedApiKey(String token, String lookupId) {
    }

    public record ParsedApiKey(String lookupId, String token) {
    }
}
