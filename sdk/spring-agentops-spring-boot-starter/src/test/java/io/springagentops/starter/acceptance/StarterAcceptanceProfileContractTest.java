package io.springagentops.starter.acceptance;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import static org.assertj.core.api.Assertions.assertThat;

final class StarterAcceptanceProfileContractTest {

    @Test
    void pomExposesOneRunnableAcceptanceProfile() throws Exception {
        Path repositoryRoot = repositoryRoot();
        DocumentBuilderFactory documents = DocumentBuilderFactory.newInstance();
        documents.setNamespaceAware(true);
        Document pom = documents.newDocumentBuilder().parse(repositoryRoot.resolve(
                "sdk/spring-agentops-spring-boot-starter/pom.xml").toFile());
        var xpath = XPathFactory.newInstance().newXPath();

        double profileCount = (double) xpath.evaluate(
                "count(/*[local-name()='project']/*[local-name()='profiles']"
                        + "/*[local-name()='profile'][*[local-name()='id']="
                        + "'starter-acceptance'])",
                pom,
                XPathConstants.NUMBER);
        String include = xpath.evaluate(
                "string(/*[local-name()='project']/*[local-name()='profiles']"
                        + "/*[local-name()='profile'][*[local-name()='id']="
                        + "'starter-acceptance']/*[local-name()='build']"
                        + "/*[local-name()='plugins']/*[local-name()='plugin']"
                        + "[*[local-name()='artifactId']='maven-failsafe-plugin']"
                        + "/*[local-name()='configuration']/*[local-name()='includes']"
                        + "/*[local-name()='include'])",
                pom);

        assertThat(profileCount).isEqualTo(1.0);
        assertThat(include).isEqualTo("**/*AcceptanceIT.java");
    }

    @Test
    void compatibilityManifestPinsTheExecutedSpringAiVersions() throws Exception {
        JsonNode manifest = new ObjectMapper().readTree(repositoryRoot().resolve(
                "specs/002-spring-boot-starter/contracts/compatibility-matrix.json")
                .toFile());

        List<String> versions = new java.util.ArrayList<>();
        manifest.at("/springAi/ci").forEach(node -> versions.add(node.asText()));

        assertThat(versions).containsExactly("1.1.0", "1.1.7");
    }

    private static Path repositoryRoot() {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("mvnw.cmd"))
                    && Files.isDirectory(current.resolve("specs"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Cannot locate repository root");
    }
}
