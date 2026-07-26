package io.springagentops.github;

import java.net.URI;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {
        GitHubWebhookController.class,
        GitHubRepositoryController.class
})
public final class GitHubProblemHandler {

    @ExceptionHandler(GitHubAppException.class)
    public ResponseEntity<Problem> githubProblem(GitHubAppException exception) {
        Problem problem = new Problem(
                URI.create("urn:spring-agentops:problem:"
                        + exception.code().toLowerCase().replace('_', '-')),
                exception.status(), exception.code(), exception.getMessage());
        return ResponseEntity.status(exception.status())
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    public record Problem(URI type, int status, String code, String message) { }
}
