package io.springagentops.evaluation;

import java.net.IDN;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class EvaluationEndpointPolicy {

    @FunctionalInterface
    public interface HostResolver {
        List<InetAddress> resolve(String host) throws UnknownHostException;
    }

    private final HostResolver resolver;
    private final Set<String> allowedLoopbackHosts;

    public EvaluationEndpointPolicy(HostResolver resolver, Set<String> allowedLoopbackHosts) {
        this.resolver = resolver;
        this.allowedLoopbackHosts = allowedLoopbackHosts.stream()
                .map(EvaluationEndpointPolicy::normalizeHost).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public static EvaluationEndpointPolicy system(Set<String> allowedLoopbackHosts) {
        return new EvaluationEndpointPolicy(host -> List.of(InetAddress.getAllByName(host)), allowedLoopbackHosts);
    }

    public SafeEndpoint validate(String value) {
        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException | NullPointerException exception) {
            throw invalid("ENDPOINT_INVALID", "agent endpoint must be an absolute URI");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw invalid("ENDPOINT_SCHEME", "agent endpoint must use HTTPS");
        }
        if (uri.getUserInfo() != null) {
            throw invalid("ENDPOINT_CREDENTIALS", "agent endpoint must not contain credentials");
        }
        if (uri.getFragment() != null) {
            throw invalid("ENDPOINT_FRAGMENT", "agent endpoint must not contain a fragment");
        }
        if (uri.getRawQuery() != null) {
            throw invalid("ENDPOINT_QUERY", "agent endpoint query parameters are not allowed; use secretRef");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw invalid("ENDPOINT_INVALID", "agent endpoint must contain a host");
        }
        if (uri.getPort() == 0 || uri.getPort() < -1 || uri.getPort() > 65_535) {
            throw invalid("ENDPOINT_INVALID", "agent endpoint contains an invalid port");
        }
        String host = normalizeHost(uri.getHost());
        List<InetAddress> addresses;
        try {
            addresses = List.copyOf(resolver.resolve(host));
        } catch (UnknownHostException exception) {
            throw invalid("ENDPOINT_UNRESOLVED", "agent endpoint host could not be resolved");
        }
        if (addresses.isEmpty()) {
            throw invalid("ENDPOINT_UNRESOLVED", "agent endpoint host resolved to no addresses");
        }
        boolean loopbackAllowed = allowedLoopbackHosts.contains(host);
        for (InetAddress address : addresses) {
            if (blocked(address, loopbackAllowed)) {
                throw invalid("ENDPOINT_BLOCKED", "agent endpoint resolves to a blocked network");
            }
        }
        return new SafeEndpoint(uri.normalize(), addresses);
    }

    private static boolean blocked(InetAddress address, boolean loopbackAllowed) {
        byte[] raw = address.getAddress();
        boolean uniqueLocalV6 = raw.length == 16 && (raw[0] & 0xfe) == 0xfc;
        boolean metadata = raw.length == 4 && (raw[0] & 0xff) == 169
                && (raw[1] & 0xff) == 254 && (raw[2] & 0xff) == 169 && (raw[3] & 0xff) == 254;
        if (address.isLoopbackAddress()) {
            return !loopbackAllowed;
        }
        return address.isAnyLocalAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || address.isMulticastAddress() || uniqueLocalV6 || metadata;
    }

    private static String normalizeHost(String host) {
        return IDN.toASCII(host).toLowerCase(Locale.ROOT);
    }

    private static EvaluationException invalid(String code, String message) {
        return new EvaluationException(422, code, message);
    }

    public record SafeEndpoint(URI uri, List<InetAddress> addresses) {
        public SafeEndpoint { addresses = List.copyOf(addresses); }
    }
}
