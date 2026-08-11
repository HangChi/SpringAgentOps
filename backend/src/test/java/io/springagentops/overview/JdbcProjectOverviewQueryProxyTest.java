package io.springagentops.overview;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;

class JdbcProjectOverviewQueryProxyTest {

    @Test
    void supportsSpringClassBasedRepositoryProxying() {
        ProxyFactory factory = new ProxyFactory(new JdbcProjectOverviewQuery(mock(JdbcTemplate.class)));
        factory.setProxyTargetClass(true);

        assertThatCode(factory::getProxy).doesNotThrowAnyException();
    }
}
