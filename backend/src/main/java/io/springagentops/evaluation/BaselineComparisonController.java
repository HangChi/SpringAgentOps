package io.springagentops.evaluation;

import java.net.URI;
import java.security.Principal;
import java.util.UUID;

import io.springagentops.evaluation.BaselineComparisonManagement.CreateComparison;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public final class BaselineComparisonController {
    private final BaselineComparisonManagement comparisons;
    private final EvaluationProjectAuthorizer authorizer;

    public BaselineComparisonController(BaselineComparisonManagement comparisons,
                                        EvaluationProjectAuthorizer authorizer) {
        this.comparisons = comparisons;
        this.authorizer = authorizer;
    }

    @PutMapping("/evaluation-suites/{suiteId}/baselines/{channel}")
    public ResponseEntity<?> setBaseline(@PathVariable String projectId, @PathVariable UUID suiteId,
                                         @PathVariable String channel, @RequestBody SetBaseline command,
                                         Principal principal) {
        write(principal, projectId);
        if (command == null) throw invalid();
        return ok(comparisons.setBaseline(projectId, principal.getName(), suiteId, channel,
                command.runId(), command.expectedVersion()));
    }

    @GetMapping("/evaluation-suites/{suiteId}/baselines/{channel}")
    public ResponseEntity<?> getBaseline(@PathVariable String projectId, @PathVariable UUID suiteId,
                                         @PathVariable String channel, Principal principal) {
        read(principal, projectId);
        return ok(comparisons.getBaseline(projectId, suiteId, channel).orElseThrow(BaselineComparisonController::notFound));
    }

    @PostMapping("/evaluation-comparisons")
    public ResponseEntity<?> compare(@PathVariable String projectId,
                                     @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                     @RequestBody CreateComparison command, Principal principal) {
        write(principal, projectId);
        if (key == null || key.isBlank()) {
            throw new EvaluationException(400, "MISSING_IDEMPOTENCY_KEY", "Idempotency-Key header is required");
        }
        var created = comparisons.compare(projectId, principal.getName(), key, command);
        return ResponseEntity.created(URI.create("/api/v1/projects/" + projectId
                        + "/evaluation-comparisons/" + created.id()))
                .cacheControl(CacheControl.noStore()).body(created);
    }

    @GetMapping("/evaluation-comparisons")
    public ResponseEntity<?> listComparisons(@PathVariable String projectId,
                                             @RequestParam(defaultValue = "50") int limit,
                                             @RequestParam(required = false) String cursor,
                                             Principal principal) {
        read(principal, projectId);
        return ok(comparisons.listComparisons(projectId, limit, cursor));
    }

    @GetMapping("/evaluation-comparisons/{comparisonId}")
    public ResponseEntity<?> getComparison(@PathVariable String projectId, @PathVariable UUID comparisonId,
                                           Principal principal) {
        read(principal, projectId);
        return ok(comparisons.getComparison(projectId, comparisonId).orElseThrow(BaselineComparisonController::notFound));
    }

    private ResponseEntity<?> ok(Object body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    private void read(Principal principal, String projectId) {
        if (!authorizer.canRead(principal, projectId)) throw notFound();
    }

    private void write(Principal principal, String projectId) {
        if (!authorizer.canWrite(principal, projectId)) throw notFound();
    }

    private static EvaluationException invalid() {
        return new EvaluationException(400, "INVALID_REQUEST", "request body is required");
    }

    private static EvaluationException notFound() {
        return new EvaluationException(404, "RESOURCE_NOT_FOUND", "Evaluation resource was not found");
    }

    public record SetBaseline(UUID runId, long expectedVersion) { }
}
