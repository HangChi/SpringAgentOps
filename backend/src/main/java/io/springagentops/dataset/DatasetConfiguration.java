package io.springagentops.dataset;

import java.time.Clock;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.dataset.internal.JdbcDatasetAuditPort;
import io.springagentops.dataset.internal.JdbcDatasetManagement;
import io.springagentops.dataset.internal.JdbcDatasetSnapshotPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Fallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(DatasetProperties.class)
public class DatasetConfiguration {

    @Bean
    DatasetJsonlCodec datasetJsonlCodec(ObjectMapper json, DatasetProperties properties) {
        return new DatasetJsonlCodec(json, properties);
    }

    @Bean
    @ConditionalOnMissingBean(DatasetAuditPort.class)
    DatasetAuditPort jdbcDatasetAuditPort(JdbcTemplate jdbc) {
        return new JdbcDatasetAuditPort(jdbc);
    }

    @Bean
    @ConditionalOnMissingBean(DatasetVersionReferencePort.class)
    DatasetVersionReferencePort unreferencedDatasetVersions() {
        return (projectId, versionId) -> false;
    }

    @Bean
    @Fallback
    @ConditionalOnMissingBean(DatasetProjectAuthorizer.class)
    DefaultDenyingDatasetProjectAuthorizer defaultDenyingDatasetProjectAuthorizer() {
        return new DefaultDenyingDatasetProjectAuthorizer();
    }

    @Bean
    DatasetSnapshotPort datasetSnapshotPort(JdbcTemplate jdbc, ObjectMapper json) {
        return new JdbcDatasetSnapshotPort(jdbc, json);
    }

    @Bean
    JdbcDatasetManagement jdbcDatasetManagement(
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            ObjectMapper json,
            DatasetJsonlCodec codec,
            ObjectProvider<Clock> clock,
            DatasetVersionReferencePort references,
            DatasetAuditPort audit) {
        return new JdbcDatasetManagement(
                jdbc, transactions, json, codec, clock.getIfAvailable(Clock::systemUTC), references, audit);
    }

    @Fallback
    public static final class DefaultDenyingDatasetProjectAuthorizer implements DatasetProjectAuthorizer {
        @Override public boolean canRead(java.security.Principal principal, String projectId) { return false; }
        @Override public boolean canWrite(java.security.Principal principal, String projectId) { return false; }
    }
}
