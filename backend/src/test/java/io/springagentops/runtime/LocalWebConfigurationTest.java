package io.springagentops.runtime;

import java.security.Principal;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = LocalWebConfigurationTest.TestApplication.class,
        properties = {
                "springagentops.local.enabled=true",
                "spring.autoconfigure.exclude="
                        + "org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration,"
                        + "org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration"
        })
@AutoConfigureMockMvc
final class LocalWebConfigurationTest {

    private final MockMvc mvc;

    @Autowired
    LocalWebConfigurationTest(MockMvc mvc) {
        this.mvc = mvc;
    }

    @Test
    void localHealthEndpointHasOneUnambiguousPublicMapping() throws Exception {
        mvc.perform(get("/healthz"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.mode").value("local"));
    }

    @Test
    void localRequestsReceiveAStablePrincipalForProjectAuthorization() throws Exception {
        mvc.perform(get("/local-principal"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("local-quickstart"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({LocalWebConfiguration.class, TestPrincipalController.class})
    static class TestApplication {
    }

    @RestController
    static final class TestPrincipalController {
        @GetMapping("/local-principal")
        Map<String, String> principal(Principal principal) {
            return Map.of("name", principal == null ? "absent" : principal.getName());
        }
    }
}
