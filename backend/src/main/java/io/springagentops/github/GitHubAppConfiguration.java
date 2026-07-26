package io.springagentops.github;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.springagentops.github.internal.GitHubOutboxWorker;
import io.springagentops.github.internal.HttpGitHubInstallationTokenClient;
import io.springagentops.github.internal.JdbcGitHubAuditPort;
import io.springagentops.github.internal.JdbcGitHubRepositoryManagement;
import io.springagentops.github.internal.JdbcGitHubWebhookStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
    @ConditionalOnMissingBean(GitHubProjectAuthorizer.class)
    GitHubProjectAuthorizer defaultDenyingGitHubProjectAuthorizer() {
        return new GitHubProjectAuthorizer() {
            @Override
            public boolean canRead(java.security.Principal principal, String projectId) {
                return false;
            }

            @Override
            public boolean canWrite(java.security.Principal principal, String projectId) {
                return false;
            }
        };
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
}
