package io.springagentops.trace.query;

import java.time.Clock;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.springagentops.trace.query.internal.CursorCodec;
import io.springagentops.trace.query.internal.JdbcTraceQueryRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TraceQueryProperties.class)
public class TraceQueryConfiguration {

    @Bean
    JdbcTraceQueryRepository jdbcTraceQueryRepository(JdbcTemplate jdbc, ObjectMapper json) {
        return new JdbcTraceQueryRepository(jdbc, json);
    }

    @Bean
    CursorCodec traceQueryCursorCodec(TraceQueryProperties properties) {
        return new CursorCodec(properties.cursorSecretBytes());
    }

    @Bean
    @ConditionalOnMissingBean(ProjectAccessAuthorizer.class)
    ProjectAccessAuthorizer defaultDenyingProjectAccessAuthorizer() {
        return (principal, projectId) -> false;
    }

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock traceQueryClock() {
        return Clock.systemUTC();
    }
}
