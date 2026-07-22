package io.springagentops.evaluation;

import java.net.InetAddress;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

final class EvaluationEndpointPolicyTest {

    @Test
    void acceptsPublicHttpsAndPinsEveryResolvedAddress() throws Exception {
        EvaluationEndpointPolicy policy = new EvaluationEndpointPolicy(
                host -> List.of(InetAddress.getByName("203.0.113.10")), Set.of());

        EvaluationEndpointPolicy.SafeEndpoint endpoint = policy.validate("https://agent.example/v1/invoke");

        assertThat(endpoint.uri().toString()).isEqualTo("https://agent.example/v1/invoke");
        assertThat(endpoint.addresses()).extracting(InetAddress::getHostAddress)
                .containsExactly("203.0.113.10");
    }

    @Test
    void rejectsNonHttpsCredentialsFragmentsAndBlockedAddressClasses() throws Exception {
        assertBlocked("http://agent.example/invoke", "ENDPOINT_SCHEME", "8.8.8.8");
        assertBlocked("https://user:secret@agent.example/invoke", "ENDPOINT_CREDENTIALS", "8.8.8.8");
        assertBlocked("https://agent.example/invoke#fragment", "ENDPOINT_FRAGMENT", "8.8.8.8");
        assertBlocked("https://agent.example/invoke?token=secret", "ENDPOINT_QUERY", "8.8.8.8");
        assertBlocked("https://agent.example/invoke", "ENDPOINT_BLOCKED", "127.0.0.1");
        assertBlocked("https://agent.example/invoke", "ENDPOINT_BLOCKED", "10.1.2.3");
        assertBlocked("https://agent.example/invoke", "ENDPOINT_BLOCKED", "169.254.169.254");
        assertBlocked("https://agent.example/invoke", "ENDPOINT_BLOCKED", "fc00::1");
    }

    @Test
    void loopbackRequiresAnExplicitDevelopmentAllowlist() throws Exception {
        EvaluationEndpointPolicy policy = new EvaluationEndpointPolicy(
                host -> List.of(InetAddress.getByName("127.0.0.1")), Set.of("dev-agent.local"));

        assertThat(policy.validate("https://dev-agent.local/invoke").addresses()).hasSize(1);
        assertThatThrownBy(() -> policy.validate("https://localhost/invoke"))
                .isInstanceOf(EvaluationException.class)
                .extracting(error -> ((EvaluationException) error).code())
                .isEqualTo("ENDPOINT_BLOCKED");
    }

    @Test
    void dnsFailureIsFailClosed() {
        EvaluationEndpointPolicy policy = new EvaluationEndpointPolicy(
                host -> { throw new java.net.UnknownHostException(host); }, Set.of());

        assertThatThrownBy(() -> policy.validate("https://missing.example/invoke"))
                .isInstanceOf(EvaluationException.class)
                .extracting(error -> ((EvaluationException) error).code())
                .isEqualTo("ENDPOINT_UNRESOLVED");
    }

    @Test
    void everyValidationPerformsFreshDnsResolutionForRebindingDefense() throws Exception {
        AtomicInteger resolutions = new AtomicInteger();
        EvaluationEndpointPolicy policy = new EvaluationEndpointPolicy(host -> {
            resolutions.incrementAndGet();
            return List.of(InetAddress.getByName("8.8.8.8"));
        }, Set.of());
        policy.validate("https://agent.example/invoke");
        policy.validate("https://agent.example/invoke");
        assertThat(resolutions).hasValue(2);
    }

    private static void assertBlocked(String uri, String code, String address) throws Exception {
        EvaluationEndpointPolicy policy = new EvaluationEndpointPolicy(
                host -> List.of(InetAddress.getByName(address)), Set.of());
        assertThatThrownBy(() -> policy.validate(uri))
                .isInstanceOf(EvaluationException.class)
                .extracting(error -> ((EvaluationException) error).code())
                .isEqualTo(code);
    }
}
