package io.springagentops.starter.contract;

import java.io.File;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import io.springagentops.starter.autoconfigure.SpringAgentOpsAutoConfiguration;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

final class PublicApiSignatureTest {

    private final PublicApiSnapshot snapshot = PublicApiSnapshot.load("contracts/002/public-api.json");

    @Test
    void autoConfigurationClassMatchesTheApprovedPublicSignature() throws Exception {
        Class<?> approved = Class.forName(snapshot.autoConfigurationClass());

        assertThat(approved).isEqualTo(SpringAgentOpsAutoConfiguration.class);
        assertThat(Modifier.isPublic(approved.getModifiers())).isTrue();
    }

    @Test
    void starterPublishesOnlyTheApprovedImplementedTopLevelType() throws Exception {
        assertThat(publicProductionTopLevelTypes())
                .containsExactly(snapshot.autoConfigurationClass());
    }

    private Set<String> publicProductionTopLevelTypes() throws Exception {
        Path classesRoot = Path.of(SpringAgentOpsAutoConfiguration.class
                .getProtectionDomain().getCodeSource().getLocation().toURI());
        Path packageRoot = classesRoot.resolve("io/springagentops/starter");
        Set<String> publicTypes = new TreeSet<>();

        try (Stream<Path> paths = Files.walk(packageRoot)) {
            for (Path classFile : paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".class"))
                    .filter(path -> !path.getFileName().toString().contains("$"))
                    .toList()) {
                String relative = classesRoot.relativize(classFile).toString();
                String className = relative.substring(0, relative.length() - ".class".length())
                        .replace(File.separatorChar, '.');
                Class<?> type = Class.forName(className, false,
                        SpringAgentOpsAutoConfiguration.class.getClassLoader());
                if (Modifier.isPublic(type.getModifiers())) {
                    publicTypes.add(type.getName());
                }
            }
        }
        return publicTypes;
    }
}
