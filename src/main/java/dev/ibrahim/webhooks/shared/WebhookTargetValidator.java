package dev.ibrahim.webhooks.shared;

import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;

@Component
public class WebhookTargetValidator {

    private final WebhookSecurityProperties properties;

    public WebhookTargetValidator(WebhookSecurityProperties properties) {
        this.properties = properties;
    }

    public URI validateAndNormalize(String value) {
        URI uri = parse(value);
        validateResolvedAddresses(uri.getHost());
        return uri;
    }

    private URI parse(String value) {
        try {
            URI uri = new URI(value.trim()).normalize();
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!(scheme.equals("http") || scheme.equals("https")) || uri.getHost() == null) {
                throw new IllegalArgumentException("targetUrl must be an absolute HTTP or HTTPS URL");
            }
            if (uri.getUserInfo() != null) {
                throw new IllegalArgumentException("targetUrl must not contain user information");
            }
            if (uri.getFragment() != null) {
                throw new IllegalArgumentException("targetUrl must not contain a fragment");
            }
            return new URI(
                    scheme,
                    null,
                    uri.getHost().toLowerCase(Locale.ROOT),
                    uri.getPort(),
                    uri.getPath(),
                    uri.getQuery(),
                    null
            );
        } catch (URISyntaxException exception) {
            throw new IllegalArgumentException("targetUrl must be a valid URL");
        }
    }

    private void validateResolvedAddresses(String host) {
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (!properties.isAllowPrivateTargets() && isForbidden(address)) {
                    throw new IllegalArgumentException("targetUrl must not resolve to a private or local address");
                }
            }
        } catch (UnknownHostException exception) {
            throw new IllegalArgumentException("targetUrl host could not be resolved");
        }
    }

    private boolean isForbidden(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }

        if (address instanceof Inet4Address) {
            byte[] bytes = address.getAddress();
            int first = Byte.toUnsignedInt(bytes[0]);
            int second = Byte.toUnsignedInt(bytes[1]);
            return first == 0
                    || (first == 100 && second >= 64 && second <= 127)
                    || (first == 192 && second == 0)
                    || (first == 198 && (second == 18 || second == 19))
                    || first >= 240;
        }

        if (address instanceof Inet6Address) {
            byte first = address.getAddress()[0];
            return (first & 0xfe) == 0xfc;
        }

        return false;
    }
}
