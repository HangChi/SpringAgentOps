package io.springagentops.security;

import java.security.Principal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;

final class CrossProjectAuthorizationTest {

    private static final UUID PROJECT_A = UUID.randomUUID();
    private static final UUID PROJECT_B = UUID.randomUUID();
    private static final Principal ALICE = () -> "alice";
    private ProjectAccessDecisions decisions;

    @BeforeEach
    void setUp() {
        ProjectMembershipLookup memberships = new ProjectMembershipLookup() {
            @Override
            public Optional<ProjectRole> role(UUID projectId, String userId) {
                return Optional.ofNullable(Map.of(
                        PROJECT_A + ":alice", ProjectRole.MAINTAINER,
                        PROJECT_B + ":mallory", ProjectRole.OWNER)
                        .get(projectId + ":" + userId));
            }

            @Override
            public boolean isArchived(UUID projectId) {
                return false;
            }
        };
        decisions = new ProjectAccessDecisions(memberships, new ProjectAuthorizationPolicy());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("readAuthorizers")
    void everyResourceReadAuthorizerDeniesAnotherProject(
            String resource, AuthorizerFactory factory) {
        BiPredicate<Principal, String> authorizer = factory.create(decisions);

        assertThat(authorizer.test(ALICE, PROJECT_A.toString())).as(resource).isTrue();
        assertThat(authorizer.test(ALICE, PROJECT_B.toString())).as(resource).isFalse();
        assertThat(authorizer.test(null, PROJECT_A.toString())).as(resource).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("writeAuthorizers")
    void everyResourceWriteAuthorizerUsesItsServerSidePermission(
            String resource, AuthorizerFactory factory, boolean maintainerAllowed) {
        BiPredicate<Principal, String> authorizer = factory.create(decisions);

        assertThat(authorizer.test(ALICE, PROJECT_A.toString()))
                .as(resource)
                .isEqualTo(maintainerAllowed);
        assertThat(authorizer.test(ALICE, PROJECT_B.toString())).as(resource).isFalse();
    }

    private static Stream<Arguments> readAuthorizers() {
        return Stream.of(
                Arguments.of("trace", (AuthorizerFactory) decisions -> {
                    TraceQuerySecurityAuthorizer value = new TraceQuerySecurityAuthorizer(decisions);
                    return value::canRead;
                }),
                Arguments.of("dataset", (AuthorizerFactory) decisions -> {
                    DatasetSecurityAuthorizer value = new DatasetSecurityAuthorizer(decisions);
                    return value::canRead;
                }),
                Arguments.of("evaluation", (AuthorizerFactory) decisions -> {
                    EvaluationSecurityAuthorizer value = new EvaluationSecurityAuthorizer(decisions);
                    return value::canRead;
                }),
                Arguments.of("github", (AuthorizerFactory) decisions -> {
                    GitHubSecurityAuthorizer value = new GitHubSecurityAuthorizer(decisions);
                    return value::canRead;
                }));
    }

    private static Stream<Arguments> writeAuthorizers() {
        return Stream.of(
                Arguments.of("dataset", (AuthorizerFactory) decisions -> {
                    DatasetSecurityAuthorizer value = new DatasetSecurityAuthorizer(decisions);
                    return value::canWrite;
                }, true),
                Arguments.of("evaluation", (AuthorizerFactory) decisions -> {
                    EvaluationSecurityAuthorizer value = new EvaluationSecurityAuthorizer(decisions);
                    return value::canWrite;
                }, true),
                Arguments.of("github", (AuthorizerFactory) decisions -> {
                    GitHubSecurityAuthorizer value = new GitHubSecurityAuthorizer(decisions);
                    return value::canWrite;
                }, false));
    }

    @FunctionalInterface
    private interface AuthorizerFactory {
        BiPredicate<Principal, String> create(ProjectAccessDecisions decisions);
    }
}
