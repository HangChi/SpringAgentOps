package io.springagentops.evaluation;

import java.time.Clock;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.dataset.DatasetSnapshotPort;
import io.springagentops.dataset.DatasetVersionReferencePort;
import io.springagentops.evaluation.internal.HttpAgentClient;
import io.springagentops.evaluation.internal.JdbcBaselineComparisonManagement;
import io.springagentops.evaluation.internal.JdbcEvaluationManagement;
import io.springagentops.evaluation.internal.JdbcEvaluationOutputStore;
import io.springagentops.evaluation.internal.JdbcEvaluationWorker;
import io.springagentops.evaluation.internal.JdbcQualityGateManagement;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Fallback;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(EvaluationProperties.class)
public class EvaluationConfiguration {

    @Bean
    EvaluationEndpointPolicy evaluationEndpointPolicy(EvaluationProperties properties) {
        return EvaluationEndpointPolicy.system(properties.allowedLoopbackHosts());
    }

    @Bean
    @ConditionalOnMissingBean(EvaluationAuditPort.class)
    EvaluationAuditPort evaluationAuditPort(JdbcTemplate jdbc) { return new JdbcEvaluationAuditPort(jdbc); }

    @Bean
    @Fallback
    @ConditionalOnMissingBean(EvaluationProjectAuthorizer.class)
    DefaultDenyingEvaluationProjectAuthorizer defaultDenyingEvaluationProjectAuthorizer() {
        return new DefaultDenyingEvaluationProjectAuthorizer();
    }

    @Bean
    @ConditionalOnMissingBean(AgentSecretProvider.class)
    AgentSecretProvider unavailableAgentSecrets() {
        return reference -> {
            throw new EvaluationException(503, "SECRET_UNAVAILABLE",
                    "no AgentSecretProvider is configured for this secret reference");
        };
    }

    @Bean
    @ConditionalOnMissingBean(Evaluator.class)
    Evaluator unavailableEvaluator() {
        return (reference, context) -> {
            throw new EvaluationException(503, "EVALUATOR_UNAVAILABLE",
                    "no evaluator is configured for " + reference);
        };
    }

    @Bean
    EvaluationOutputStore evaluationOutputStore(JdbcTemplate jdbc, ObjectProvider<Clock> clocks) {
        return new JdbcEvaluationOutputStore(jdbc, clocks.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnMissingBean(AgentClient.class)
    AgentClient httpAgentClient(ObjectMapper json, AgentSecretProvider secrets,
                                EvaluationOutputStore outputs, ObjectProvider<Clock> clocks) {
        return new HttpAgentClient(json, secrets, outputs, clocks.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    JdbcEvaluationManagement jdbcEvaluationManagement(
            JdbcTemplate jdbc, TransactionTemplate transactions, ObjectMapper json, ObjectProvider<Clock> clocks,
            DatasetSnapshotPort snapshots, EvaluationProperties properties, EvaluationEndpointPolicy endpoints,
            EvaluationAuditPort audit) {
        return new JdbcEvaluationManagement(jdbc, transactions, json, clocks.getIfAvailable(Clock::systemUTC),
                snapshots, properties, endpoints, audit);
    }

    @Bean
    ComparisonEngine comparisonEngine() { return new ComparisonEngine(); }

    @Bean
    QualityGateEngine qualityGateEngine() { return new QualityGateEngine(); }

    @Bean
    @ConditionalOnMissingBean(QualityGateEventPort.class)
    QualityGateEventPort qualityGateEventPort() { return summary -> { }; }

    @Bean
    JdbcBaselineComparisonManagement jdbcBaselineComparisonManagement(
            JdbcTemplate jdbc, TransactionTemplate transactions, ObjectMapper json, ObjectProvider<Clock> clocks,
            EvaluationAuditPort audit, ComparisonEngine engine) {
        return new JdbcBaselineComparisonManagement(jdbc, transactions, json,
                clocks.getIfAvailable(Clock::systemUTC), audit, engine);
    }

    @Bean
    JdbcQualityGateManagement jdbcQualityGateManagement(
            JdbcTemplate jdbc, TransactionTemplate transactions, ObjectMapper json, ObjectProvider<Clock> clocks,
            EvaluationAuditPort audit, QualityGateEngine engine, QualityGateEventPort events) {
        return new JdbcQualityGateManagement(jdbc, transactions, json,
                clocks.getIfAvailable(Clock::systemUTC), audit, engine, events);
    }

    @Bean
    JdbcEvaluationWorker jdbcEvaluationWorker(
            JdbcTemplate jdbc, TransactionTemplate transactions, ObjectMapper json, ObjectProvider<Clock> clocks,
            EvaluationProperties properties, EvaluationEndpointPolicy endpoints, AgentClient agent,
            Evaluator evaluator, EvaluationAuditPort audit) {
        return new JdbcEvaluationWorker(jdbc, transactions, json, clocks.getIfAvailable(Clock::systemUTC),
                properties, endpoints, agent, evaluator, audit);
    }

    @Bean
    EvaluationJobPump evaluationJobPump(JdbcEvaluationWorker worker, EvaluationProperties properties) {
        return new EvaluationJobPump(worker, properties.maxConcurrency());
    }

    @Bean
    @Primary
    DatasetVersionReferencePort evaluationDatasetVersionReferences(JdbcTemplate jdbc) {
        return (projectId, versionId) -> {
            byte[] id = java.nio.ByteBuffer.allocate(16).putLong(versionId.getMostSignificantBits())
                    .putLong(versionId.getLeastSignificantBits()).array();
            Integer count = jdbc.queryForObject("SELECT ((SELECT COUNT(*) FROM evaluation_suite "
                            + "WHERE project_id=? AND dataset_version_id=?) + (SELECT COUNT(*) FROM evaluation_run "
                            + "WHERE project_id=? AND dataset_version_id=?))", Integer.class,
                    projectId, id, projectId, id);
            return count != null && count > 0;
        };
    }

    @Fallback
    public static final class DefaultDenyingEvaluationProjectAuthorizer implements EvaluationProjectAuthorizer {
        @Override public boolean canRead(java.security.Principal principal, String projectId) { return false; }
        @Override public boolean canWrite(java.security.Principal principal, String projectId) { return false; }
    }
}
