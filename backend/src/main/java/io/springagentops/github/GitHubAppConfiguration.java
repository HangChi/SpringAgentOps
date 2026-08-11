package io.springagentops.github;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.evaluation.BaselineComparisonManagement;
import io.springagentops.evaluation.EvaluationManagement;
import io.springagentops.evaluation.QualityGateManagement;
import io.micrometer.core.instrument.MeterRegistry;
import io.springagentops.github.internal.GitHubOutboxWorker;
import io.springagentops.github.internal.HttpGitHubInstallationTokenClient;
import io.springagentops.github.internal.HttpGitHubPrCheckClient;
import io.springagentops.github.internal.JdbcGitHubAuditPort;
import io.springagentops.github.internal.JdbcPrCheckStore;
import io.springagentops.github.internal.JdbcGitHubRepositoryManagement;
import io.springagentops.github.internal.JdbcGitHubWebhookStore;
import io.springagentops.github.internal.PlatformEvaluationCommandPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Fallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GitHubAppProperties.class)
public class GitHubAppConfiguration {

    @Bean
    GitHubAppManifest gitHubAppManifest() {
        return GitHubAppManifest.defaults();
    }

    @Bean
    @ConditionalOnMissingBean(GitHubWebhookRateLimiter.class)
    GitHubWebhookRateLimiter gitHubWebhookRateLimiter(GitHubAppProperties properties) {
        return new FixedWindowGitHubWebhookRateLimiter(
                properties.webhookRateLimit(), properties.webhookRateWindow());
    }

    @Bean
    @ConditionalOnMissingBean(GitHubAuditPort.class)
    GitHubAuditPort gitHubAuditPort(JdbcTemplate jdbc) {
        return new JdbcGitHubAuditPort(jdbc);
    }

    @Bean
    GitHubWebhookStore gitHubWebhookStore(
            JdbcTemplate jdbc, TransactionTemplate transactions,
            ObjectMapper json, ObjectProvider<Clock> clocks) {
        return new JdbcGitHubWebhookStore(
                jdbc, transactions, json, clocks.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    GitHubRepositoryManagement gitHubRepositoryManagement(
            JdbcTemplate jdbc, TransactionTemplate transactions,
            ObjectProvider<Clock> clocks, GitHubAuditPort audit) {
        return new JdbcGitHubRepositoryManagement(
                jdbc, transactions, clocks.getIfAvailable(Clock::systemUTC), audit);
    }

    @Bean
    @Fallback
    @ConditionalOnMissingBean(GitHubProjectAuthorizer.class)
    DefaultDenyingGitHubProjectAuthorizer defaultDenyingGitHubProjectAuthorizer() {
        return new DefaultDenyingGitHubProjectAuthorizer();
    }

    @Bean
    @ConditionalOnBean(GitHubWebhookSecretProvider.class)
    GitHubWebhookVerifier gitHubWebhookVerifier(GitHubWebhookSecretProvider secrets) {
        return new GitHubWebhookVerifier(secrets);
    }

    @Bean
    @ConditionalOnBean(GitHubWebhookVerifier.class)
    GitHubWebhookReceiver gitHubWebhookReceiver(
            ObjectMapper json, GitHubWebhookVerifier verifier,
            GitHubWebhookStore store, GitHubAppManifest manifest,
            GitHubAppProperties properties, GitHubWebhookRateLimiter rateLimiter,
            MeterRegistry meters, ObjectProvider<Clock> clocks) {
        return new GitHubWebhookReceiver(json, verifier, store, manifest, properties,
                rateLimiter, meters, clocks.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnBean(GitHubPrivateKeyProvider.class)
    GitHubAppJwtProvider gitHubAppJwtProvider(
            GitHubPrivateKeyProvider keys, ObjectProvider<Clock> clocks, ObjectMapper json) {
        return new RsaGitHubAppJwtProvider(
                keys, clocks.getIfAvailable(Clock::systemUTC), json);
    }

    @Bean
    @ConditionalOnBean(GitHubAppJwtProvider.class)
    GitHubInstallationTokenClient gitHubInstallationTokenClient(
            GitHubAppJwtProvider jwt, ObjectMapper json) {
        return new HttpGitHubInstallationTokenClient(
                URI.create("https://api.github.com"), jwt, json, Duration.ofSeconds(10));
    }

    @Bean
    @ConditionalOnBean(GitHubInstallationTokenClient.class)
    GitHubInstallationTokenProvider gitHubInstallationTokenProvider(
            GitHubRepositoryManagement repositories,
            GitHubInstallationTokenClient client,
            ObjectProvider<Clock> clocks,
            GitHubAppProperties properties) {
        return new GitHubInstallationTokenProvider(repositories, client,
                clocks.getIfAvailable(Clock::systemUTC), properties.tokenRefreshSkew());
    }

    @Bean
    @ConditionalOnBean(GitHubEventPublisher.class)
    GitHubOutboxWorker gitHubOutboxWorker(
            JdbcTemplate jdbc, TransactionTemplate transactions, ObjectMapper json,
            ObjectProvider<Clock> clocks, GitHubEventPublisher publisher,
            GitHubAppProperties properties) {
        return new GitHubOutboxWorker(jdbc, transactions, json,
                clocks.getIfAvailable(Clock::systemUTC), publisher,
                properties);
    }

    @Bean
    @ConditionalOnMissingBean(PrCheckStore.class)
    PrCheckStore prCheckStore(
            JdbcTemplate jdbc, TransactionTemplate transactions, ObjectMapper json) {
        return new JdbcPrCheckStore(jdbc, transactions, json);
    }

    @Bean
    @ConditionalOnMissingBean(EvaluationCommandPort.class)
    EvaluationCommandPort evaluationCommandPort(
            EvaluationManagement evaluations,
            BaselineComparisonManagement comparisons,
            QualityGateManagement gates,
            GitHubAppProperties properties) {
        return new PlatformEvaluationCommandPort(
                evaluations, comparisons, gates, properties.prCheckDetailsBase());
    }

    @Bean
    @ConditionalOnBean(GitHubInstallationTokenProvider.class)
    HttpGitHubPrCheckClient httpGitHubPrCheckClient(
            GitHubInstallationTokenProvider tokens, ObjectMapper json,
            GitHubAppProperties properties) {
        return new HttpGitHubPrCheckClient(
                properties.prCheckApiBase(), tokens, json, properties.prCheckTimeout());
    }

    @Bean
    @ConditionalOnBean(HttpGitHubPrCheckClient.class)
    PrCheckOrchestrator prCheckOrchestrator(
            PrCheckStore store, HttpGitHubPrCheckClient github,
            EvaluationCommandPort evaluations, ObjectProvider<Clock> clocks,
            GitHubAppProperties properties) {
        return new PrCheckOrchestrator(store, github, github, evaluations,
                new PrCheckTriggerPolicy(), new PrCheckSummaryFormatter(),
                clocks.getIfAvailable(Clock::systemUTC),
                properties.prCheckGithubAttempts());
    }

    @Bean
    @ConditionalOnBean(PrCheckOrchestrator.class)
    @ConditionalOnMissingBean(GitHubEventPublisher.class)
    GitHubEventPublisher prCheckGitHubEventPublisher(PrCheckOrchestrator orchestrator) {
        return (event, idempotencyKey) -> orchestrator.handle(event);
    }

    @Bean
    @ConditionalOnBean(PrCheckOrchestrator.class)
    PrCheckJobPump prCheckJobPump(
            PrCheckStore store, PrCheckOrchestrator orchestrator,
            ObjectProvider<Clock> clocks, GitHubAppProperties properties) {
        return new PrCheckJobPump(store, orchestrator,
                clocks.getIfAvailable(Clock::systemUTC), properties.prCheckRecoveryBatch());
    }

    @Fallback
    public static final class DefaultDenyingGitHubProjectAuthorizer implements GitHubProjectAuthorizer {
        @Override public boolean canRead(java.security.Principal principal, String projectId) { return false; }
        @Override public boolean canWrite(java.security.Principal principal, String projectId) { return false; }
    }
}
