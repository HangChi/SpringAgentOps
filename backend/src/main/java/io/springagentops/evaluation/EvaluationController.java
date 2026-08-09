package io.springagentops.evaluation;

import java.net.URI;
import java.security.Principal;
import java.util.Map;
import java.util.UUID;

import io.springagentops.evaluation.EvaluationManagement.CreateSuite;
import io.springagentops.evaluation.EvaluationManagement.UpdateSuite;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public final class EvaluationController {
    private final EvaluationManagement evaluations;
    private final EvaluationProjectAuthorizer authorizer;

    public EvaluationController(EvaluationManagement evaluations, EvaluationProjectAuthorizer authorizer) {
        this.evaluations = evaluations;
        this.authorizer = authorizer;
    }

    @PostMapping("/evaluation-suites")
    public ResponseEntity<?> createSuite(@PathVariable String projectId, @RequestBody CreateSuite command,
                                         Principal principal) {
        write(principal, projectId);
        var created = evaluations.createSuite(projectId, principal.getName(), command);
        return ResponseEntity.created(URI.create("/api/v1/projects/" + projectId
                        + "/evaluation-suites/" + created.id()))
                .cacheControl(CacheControl.noStore()).body(created);
    }

    @GetMapping("/evaluation-suites")
    public ResponseEntity<?> listSuites(@PathVariable String projectId,
                                        @org.springframework.web.bind.annotation.RequestParam(required = false) String query,
                                        @org.springframework.web.bind.annotation.RequestParam(defaultValue = "100") int limit,
                                        @org.springframework.web.bind.annotation.RequestParam(required = false) String cursor,
                                        Principal principal) {
        read(principal, projectId);
        return ok(evaluations.listSuites(projectId,
                new EvaluationManagement.SuiteFilters(query, limit, cursor)));
    }

    @GetMapping("/evaluation-suites/{suiteId}")
    public ResponseEntity<?> getSuite(@PathVariable String projectId, @PathVariable UUID suiteId,
                                      Principal principal) {
        read(principal, projectId);
        return ok(evaluations.getSuite(projectId, suiteId).orElseThrow(EvaluationController::notFound));
    }

    @PatchMapping("/evaluation-suites/{suiteId}")
    public ResponseEntity<?> updateSuite(@PathVariable String projectId, @PathVariable UUID suiteId,
                                         @RequestBody UpdateSuite command, Principal principal) {
        write(principal, projectId);
        return ok(evaluations.updateSuite(projectId, principal.getName(), suiteId, command));
    }

    @PostMapping("/evaluation-runs")
    public ResponseEntity<?> createRun(@PathVariable String projectId,
                                       @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                       @RequestBody CreateRun command, Principal principal) {
        write(principal, projectId);
        if (key == null || key.isBlank()) {
            throw new EvaluationException(400, "MISSING_IDEMPOTENCY_KEY", "Idempotency-Key header is required");
        }
        var created = evaluations.createRun(projectId, principal.getName(), key, command.suiteId());
        return ResponseEntity.accepted().location(URI.create("/api/v1/projects/" + projectId
                        + "/evaluation-runs/" + created.id()))
                .cacheControl(CacheControl.noStore()).body(created);
    }

    @GetMapping("/evaluation-runs")
    public ResponseEntity<?> listRuns(@PathVariable String projectId,
                                      @org.springframework.web.bind.annotation.RequestParam(required = false) UUID suiteId,
                                      @org.springframework.web.bind.annotation.RequestParam(required = false) EvaluationManagement.RunStatus status,
                                      @org.springframework.web.bind.annotation.RequestParam(defaultValue = "100") int limit,
                                      @org.springframework.web.bind.annotation.RequestParam(required = false) String cursor,
                                      Principal principal) {
        read(principal, projectId);
        return ok(evaluations.listRuns(projectId,
                new EvaluationManagement.RunFilters(suiteId, status, limit, cursor)));
    }

    @GetMapping("/evaluation-runs/{runId}")
    public ResponseEntity<?> getRun(@PathVariable String projectId, @PathVariable UUID runId,
                                    Principal principal) {
        read(principal, projectId);
        return ok(evaluations.getRun(projectId, runId).orElseThrow(EvaluationController::notFound));
    }

    @GetMapping("/evaluation-runs/{runId}/cases")
    public ResponseEntity<?> cases(@PathVariable String projectId, @PathVariable UUID runId,
                                   Principal principal) {
        read(principal, projectId);
        return ok(Map.of("items", evaluations.listCases(projectId, runId)));
    }

    @PostMapping("/evaluation-runs/{runId}:cancel")
    public ResponseEntity<?> cancel(@PathVariable String projectId, @PathVariable UUID runId,
                                    Principal principal) {
        write(principal, projectId);
        return ok(evaluations.cancel(projectId, principal.getName(), runId));
    }

    private ResponseEntity<?> ok(Object value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
    private void read(Principal principal, String projectId) {
        if (!authorizer.canRead(principal, projectId)) throw notFound();
    }
    private void write(Principal principal, String projectId) {
        if (!authorizer.canWrite(principal, projectId)) throw notFound();
    }
    private static EvaluationException notFound() {
        return new EvaluationException(404, "RESOURCE_NOT_FOUND", "Evaluation resource was not found");
    }

    public record CreateRun(UUID suiteId) { }
}
