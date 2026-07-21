package io.springagentops.starter.acceptance;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

final class MavenWrapperMatrix {

    private static final Duration CELL_TIMEOUT = Duration.ofMinutes(5);
    private static final int OUTPUT_TAIL_LINES = 160;

    private final Path repositoryRoot;

    private MavenWrapperMatrix(Path repositoryRoot) {
        this.repositoryRoot = repositoryRoot;
    }

    static MavenWrapperMatrix fromRepositoryRoot() {
        String configured = System.getProperty("springagentops.repository-root");
        if (configured == null || configured.isBlank()) {
            throw new IllegalStateException("Missing springagentops.repository-root");
        }
        Path root = Path.of(configured).toAbsolutePath().normalize();
        if (!Files.isRegularFile(root.resolve("pom.xml"))
                || (!Files.isRegularFile(root.resolve("mvnw"))
                && !Files.isRegularFile(root.resolve("mvnw.cmd")))) {
            throw new IllegalStateException("Invalid springagentops.repository-root");
        }
        return new MavenWrapperMatrix(root);
    }

    List<Result> run(List<String> versions) throws Exception {
        List<Result> results = new ArrayList<>();
        for (String version : versions) {
            results.add(run(version));
        }
        return List.copyOf(results);
    }

    private Result run(String version) throws Exception {
        long startedAt = System.nanoTime();
        Process process = new ProcessBuilder(command(version))
                .directory(repositoryRoot.toFile())
                .redirectErrorStream(true)
                .start();
        CompletableFuture<String> output = CompletableFuture.supplyAsync(
                () -> readOutputTail(process.getInputStream()));

        boolean completed = process.waitFor(CELL_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        if (!completed) {
            process.destroy();
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
        }
        String captured = output.get(30, TimeUnit.SECONDS);
        int exitCode = completed ? process.exitValue() : -1;
        return new Result(
                version,
                exitCode,
                !completed,
                Duration.ofNanos(System.nanoTime() - startedAt),
                captured);
    }

    private List<String> command(String version) {
        List<String> command = new ArrayList<>();
        if (System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT)
                .contains("win")) {
            command.add("cmd.exe");
            command.add("/d");
            command.add("/c");
            command.add(repositoryRoot.resolve("mvnw.cmd").toString());
        }
        else {
            command.add(repositoryRoot.resolve("mvnw").toString());
        }
        command.add("--batch-mode");
        command.add("--no-transfer-progress");
        command.add("-Dspring-ai.version=" + version);
        command.add("test");
        return command;
    }

    private static String readOutputTail(InputStream input) {
        Deque<String> tail = new ArrayDeque<>(OUTPUT_TAIL_LINES);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (tail.size() == OUTPUT_TAIL_LINES) {
                    tail.removeFirst();
                }
                tail.addLast(line);
            }
        }
        catch (IOException exception) {
            return "<matrix output unavailable>";
        }
        return String.join(System.lineSeparator(), tail);
    }

    record Result(
            String version,
            int exitCode,
            boolean timedOut,
            Duration elapsed,
            String output) {
    }
}
