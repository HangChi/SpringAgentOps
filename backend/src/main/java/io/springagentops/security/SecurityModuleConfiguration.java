package io.springagentops.security;

import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.dataset.DatasetConfiguration.DefaultDenyingDatasetProjectAuthorizer;
import io.springagentops.dataset.DatasetProjectAuthorizer;
import io.springagentops.evaluation.EvaluationConfiguration.DefaultDenyingEvaluationProjectAuthorizer;
import io.springagentops.evaluation.EvaluationProjectAuthorizer;
import io.springagentops.github.GitHubAppConfiguration.DefaultDenyingGitHubProjectAuthorizer;
import io.springagentops.github.GitHubProjectAuthorizer;
import io.springagentops.ingestion.ProjectKeyAuthenticator;
import io.springagentops.security.internal.JdbcApiKeyRepository;
import io.springagentops.security.internal.JdbcCapturePolicyRepository;
import io.springagentops.security.internal.JdbcGitHubDeliveryRetentionCleaner;
import io.springagentops.security.internal.JdbcProjectRepository;
import io.springagentops.security.internal.JdbcProjectSlugDirectory;
import io.springagentops.security.internal.JdbcSecurityAuditPort;
import io.springagentops.security.internal.JdbcTraceRetentionCleaner;
import io.springagentops.security.internal.JdbcRetentionPolicyManagement;
import io.springagentops.security.internal.JdbcAuditQuery;
import io.springagentops.trace.TraceRetention;
import io.springagentops.trace.query.ProjectAccessAuthorizer;
import io.springagentops.trace.query.TraceQueryConfiguration.DefaultDenyingProjectAccessAuthorizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** Production wiring for the persistent security application services. */
@Configuration(proxyBeanMethods = false)
public class SecurityModuleConfiguration {

    @Bean
    @ConditionalOnMissingBean
    Clock securityClock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean
    SecureRandom securitySecureRandom() {
        return new SecureRandom();
    }

    @Bean
    @ConditionalOnMissingBean
    ProjectAuthorizationPolicy projectAuthorizationPolicy() {
        return new ProjectAuthorizationPolicy();
    }

    @Bean
    @ConditionalOnMissingBean
    JdbcProjectRepository jdbcProjectRepository(JdbcTemplate jdbc) {
        return new JdbcProjectRepository(jdbc);
    }

    @Bean
    @ConditionalOnMissingBean
    ProjectSlugDirectory projectSlugDirectory(JdbcTemplate jdbc) {
        return new JdbcProjectSlugDirectory(jdbc);
    }

    @Bean
    @ConditionalOnMissingBean
    ApiKeyRepository apiKeyRepository(JdbcTemplate jdbc) {
        return new JdbcApiKeyRepository(jdbc);
    }

    @Bean
    @ConditionalOnMissingBean
    CapturePolicyRepository capturePolicyRepository(
            JdbcTemplate jdbc, ObjectMapper objectMapper) {
        return new JdbcCapturePolicyRepository(jdbc, objectMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    AuditPort securityAuditPort(JdbcTemplate jdbc) {
        return new JdbcSecurityAuditPort(jdbc);
    }

    @Bean
    @ConditionalOnMissingBean
    ProjectAccessDecisions projectAccessDecisions(
            ProjectMembershipLookup memberships,
            ProjectAuthorizationPolicy authorization,
            ProjectSlugDirectory slugs) {
        return new ProjectAccessDecisions(memberships, authorization, slugs);
    }

    @Bean
    @ConditionalOnMissingBean
    ProjectPrincipalResolver projectPrincipalResolver(
            ProjectSlugDirectory slugs, ProjectMembershipLookup memberships) {
        return new ProjectPrincipalResolver(slugs, memberships);
    }

    @Bean
    @ConditionalOnMissingBean
    ProjectManagement projectManagement(
            ProjectRepository projects,
            ProjectAuthorizationPolicy authorization,
            AuditPort audit,
            Clock clock) {
        return new ProjectManagement(projects, authorization, audit, clock);
    }

    @Bean
    @ConditionalOnMissingBean
    CapturePolicyService capturePolicyService(
            CapturePolicyRepository policies, AuditPort audit, Clock clock, ProjectSlugDirectory slugs) {
        return new CapturePolicyService(policies, audit, clock, slugs);
    }

    @Bean @ConditionalOnMissingBean
    RetentionPolicyManagement retentionPolicyManagement(JdbcTemplate jdbc,AuditPort audit,Clock clock){return new JdbcRetentionPolicyManagement(jdbc,audit,clock);}

    @Bean @ConditionalOnMissingBean
    AuditQuery auditQuery(JdbcTemplate jdbc){return new JdbcAuditQuery(jdbc);}

    @Bean(initMethod = "run")
    @ConditionalOnProperty(name = "springagentops.local.enabled", havingValue = "true")
    LocalProjectBootstrap localProjectBootstrap(
            ProjectManagement projectManagement,
            ProjectRepository projects,
            ProjectSlugDirectory slugs,
            CapturePolicyRepository policies,
            CapturePolicyService capturePolicyService,
            @Value("${springagentops.local.project-id}") String projectSlug,
            @Value("${springagentops.local.environment:development}") String environment) {
        return new LocalProjectBootstrap(
                projectManagement,
                projects,
                slugs,
                policies,
                capturePolicyService,
                projectSlug,
                environment);
    }

    @Bean
    @ConditionalOnBean(ApiKeyPepperProvider.class)
    @ConditionalOnMissingBean
    ApiKeyService apiKeyService(
            ApiKeyRepository keys,
            ApiKeyPepperProvider peppers,
            SecureRandom random,
            Clock clock,
            AuditPort audit) {
        return new ApiKeyService(keys, peppers, random, clock, audit);
    }

    @Bean
    @ConditionalOnBean(ApiKeyService.class)
    @ConditionalOnMissingBean(ProjectKeyAuthenticator.class)
    ProjectKeyAuthenticator apiKeyProjectAuthenticator(ApiKeyService apiKeys, ProjectSlugDirectory slugs) {
        return new ApiKeyProjectAuthenticator(apiKeys, slugs);
    }

    @Bean
    @ConditionalOnMissingBean(
            value = ProjectAccessAuthorizer.class,
            ignored = DefaultDenyingProjectAccessAuthorizer.class)
    ProjectAccessAuthorizer traceQuerySecurityAuthorizer(ProjectAccessDecisions decisions) {
        return new TraceQuerySecurityAuthorizer(decisions);
    }

    @Bean
    @ConditionalOnMissingBean(
            value = DatasetProjectAuthorizer.class,
            ignored = DefaultDenyingDatasetProjectAuthorizer.class)
    DatasetProjectAuthorizer datasetSecurityAuthorizer(ProjectAccessDecisions decisions) {
        return new DatasetSecurityAuthorizer(decisions);
    }

    @Bean
    @ConditionalOnMissingBean(
            value = EvaluationProjectAuthorizer.class,
            ignored = DefaultDenyingEvaluationProjectAuthorizer.class)
    EvaluationProjectAuthorizer evaluationSecurityAuthorizer(ProjectAccessDecisions decisions) {
        return new EvaluationSecurityAuthorizer(decisions);
    }

    @Bean
    @ConditionalOnMissingBean(
            value = GitHubProjectAuthorizer.class,
            ignored = DefaultDenyingGitHubProjectAuthorizer.class)
    GitHubProjectAuthorizer gitHubSecurityAuthorizer(ProjectAccessDecisions decisions) {
        return new GitHubSecurityAuthorizer(decisions);
    }

    @Bean
    @ConditionalOnMissingBean
    OidcBootstrapPolicy oidcBootstrapPolicy(
            SecurityProperties properties, AuditPort audit, Clock clock) {
        return new OidcBootstrapPolicy(
                properties.getBootstrapAllowedSubjects(),
                properties.getBootstrapAllowedEmails(),
                audit,
                clock);
    }

    @Bean
    @ConditionalOnBean(TraceRetention.class)
    @ConditionalOnMissingBean
    RetentionCoordinator retentionCoordinator(
            TraceRetention traceRetention,
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            AuditPort audit,
            Clock clock) {
        return new RetentionCoordinator(
                List.of(
                        new JdbcTraceRetentionCleaner(
                                traceRetention, RetentionResource.TRACE),
                        new JdbcTraceRetentionCleaner(
                                traceRetention, RetentionResource.CONTENT),
                        new JdbcGitHubDeliveryRetentionCleaner(jdbc, transactions)),
                audit,
                clock);
    }
}
