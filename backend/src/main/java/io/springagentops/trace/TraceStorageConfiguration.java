package io.springagentops.trace;

import java.time.Clock;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.trace.internal.JdbcContentOutboxWorker;
import io.springagentops.trace.internal.JdbcRequestIdempotencyStore;
import io.springagentops.trace.internal.JdbcRetentionJobStore;
import io.springagentops.trace.internal.JdbcTraceRetentionService;
import io.springagentops.trace.internal.JdbcTraceStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TraceStorageProperties.class)
public class TraceStorageConfiguration {

    @Bean
    @ConditionalOnMissingBean(ContentStore.class)
    ContentStore localContentStore(TraceStorageProperties properties) {
        return new LocalFileContentStore(properties.getContentRoot());
    }

    @Bean
    JdbcTraceStore jdbcTraceStore(
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            ObjectMapper json,
            ContentStore contentStore,
            ObjectProvider<Clock> clock) {
        return new JdbcTraceStore(
                jdbc, transactions, json, contentStore, clock.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    JdbcRequestIdempotencyStore jdbcRequestIdempotencyStore(
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            ObjectProvider<Clock> clock) {
        return new JdbcRequestIdempotencyStore(
                jdbc, transactions, clock.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    JdbcRetentionJobStore jdbcRetentionJobStore(
            JdbcTemplate jdbc,
            TransactionTemplate transactions) {
        return new JdbcRetentionJobStore(jdbc, transactions);
    }

    @Bean
    JdbcTraceRetentionService jdbcTraceRetentionService(
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            ContentStore contentStore,
            ObjectProvider<Clock> clock) {
        return new JdbcTraceRetentionService(
                jdbc, transactions, contentStore, clock.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    JdbcContentOutboxWorker jdbcContentOutboxWorker(
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            ContentStore contentStore,
            ObjectProvider<Clock> clock,
            TraceStorageProperties properties) {
        return new JdbcContentOutboxWorker(
                jdbc,
                transactions,
                contentStore,
                clock.getIfAvailable(Clock::systemUTC),
                properties.getOutboxMaxAttempts());
    }
}
