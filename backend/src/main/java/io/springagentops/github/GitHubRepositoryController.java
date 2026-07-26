package io.springagentops.github;

import java.security.Principal;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/github/repositories")
public final class GitHubRepositoryController {
    private final GitHubRepositoryManagement repositories;
    private final GitHubProjectAuthorizer authorizer;

    public GitHubRepositoryController(
            GitHubRepositoryManagement repositories, GitHubProjectAuthorizer authorizer) {
        this.repositories = repositories;
        this.authorizer = authorizer;
    }

    @PutMapping("/{repositoryNodeId}")
    public ResponseEntity<GitHubRepositoryManagement.Binding> bind(
            @PathVariable String projectId,
            @PathVariable String repositoryNodeId,
            @RequestBody BindRepository request,
            Principal principal) {
        write(principal, projectId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                repositories.bind(projectId, principal.getName(), repositoryNodeId,
                        request.installationId()));
    }

    @GetMapping("/{repositoryNodeId}")
    public ResponseEntity<GitHubRepositoryManagement.Binding> get(
            @PathVariable String projectId,
            @PathVariable String repositoryNodeId,
            Principal principal) {
        read(principal, projectId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                repositories.get(projectId, repositoryNodeId)
                        .orElseThrow(GitHubRepositoryController::notFound));
    }

    @DeleteMapping("/{repositoryNodeId}")
    public ResponseEntity<GitHubRepositoryManagement.Binding> unbind(
            @PathVariable String projectId,
            @PathVariable String repositoryNodeId,
            @RequestHeader("If-Match") long expectedVersion,
            Principal principal) {
        write(principal, projectId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                repositories.unbind(projectId, principal.getName(), repositoryNodeId,
                        expectedVersion));
    }

    private void read(Principal principal, String projectId) {
        if (!authorizer.canRead(principal, projectId)) throw notFound();
    }

    private void write(Principal principal, String projectId) {
        if (!authorizer.canWrite(principal, projectId)) throw notFound();
    }

    private static GitHubAppException notFound() {
        return new GitHubAppException(404, "RESOURCE_NOT_FOUND",
                "GitHub repository was not found");
    }

    public record BindRepository(long installationId) { }
}
