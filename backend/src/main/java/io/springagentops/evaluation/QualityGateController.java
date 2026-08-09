package io.springagentops.evaluation;

import java.net.URI;
import java.security.Principal;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectId}")
public final class QualityGateController {
    private final QualityGateManagement gates;
    private final EvaluationProjectAuthorizer authorizer;

    public QualityGateController(QualityGateManagement gates, EvaluationProjectAuthorizer authorizer) {
        this.gates = gates;
        this.authorizer = authorizer;
    }

    @PostMapping("/quality-gates")
    public ResponseEntity<?> create(@PathVariable String projectId,
                                    @RequestBody QualityGateManagement.CreateGate command,
                                    Principal principal) {
        write(principal, projectId);
        if (command == null) throw invalid();
        var created = gates.create(projectId, principal.getName(), command);
        return ResponseEntity.created(URI.create("/api/v1/projects/" + projectId
                        + "/quality-gates/" + created.id()))
                .cacheControl(CacheControl.noStore()).body(created);
    }

    @GetMapping("/quality-gates")
    public ResponseEntity<?> list(@PathVariable String projectId,
                                  @RequestParam(defaultValue = "50") int limit, Principal principal) {
        read(principal, projectId);
        return ok(new Items<>(gates.list(projectId, limit)));
    }

    @GetMapping("/quality-gates/{gateId}/versions")
    public ResponseEntity<?> listVersions(@PathVariable String projectId, @PathVariable UUID gateId,
                                          @RequestParam(defaultValue = "50") int limit, Principal principal) {
        read(principal, projectId);
        return ok(new Items<>(gates.listVersions(projectId, gateId, limit)));
    }

    @GetMapping("/quality-gates/{gateId}/evaluations")
    public ResponseEntity<?> listEvaluations(@PathVariable String projectId, @PathVariable UUID gateId,
                                             @RequestParam(defaultValue = "50") int limit, Principal principal) {
        read(principal, projectId);
        return ok(new Items<>(gates.listEvaluations(projectId, gateId, limit)));
    }

    @PutMapping("/quality-gates/{gateId}")
    public ResponseEntity<?> update(@PathVariable String projectId, @PathVariable UUID gateId,
                                    @RequestBody QualityGateManagement.UpdateGate command,
                                    Principal principal) {
        write(principal, projectId);
        if (command == null) throw invalid();
        return ok(gates.update(projectId, principal.getName(), gateId, command));
    }

    @GetMapping("/quality-gates/{gateId}")
    public ResponseEntity<?> get(@PathVariable String projectId, @PathVariable UUID gateId,
                                 Principal principal) {
        read(principal, projectId);
        return ok(gates.get(projectId, gateId).orElseThrow(QualityGateController::notFound));
    }

    @GetMapping("/quality-gates/{gateId}/versions/{version}")
    public ResponseEntity<?> getVersion(@PathVariable String projectId, @PathVariable UUID gateId,
                                        @PathVariable long version, Principal principal) {
        read(principal, projectId);
        return ok(gates.getVersion(projectId, gateId, version)
                .orElseThrow(QualityGateController::notFound));
    }

    @PostMapping("/quality-gates/{gateId}/versions/{version}/activate")
    public ResponseEntity<?> activate(@PathVariable String projectId, @PathVariable UUID gateId,
                                      @PathVariable long version, Principal principal) {
        write(principal, projectId);
        return ok(gates.activate(projectId, principal.getName(), gateId, version));
    }

    @PostMapping("/quality-gates/{gateId}/evaluations")
    public ResponseEntity<?> evaluate(@PathVariable String projectId, @PathVariable UUID gateId,
                                      @RequestBody EvaluateGate command, Principal principal) {
        write(principal, projectId);
        if (command == null || command.comparisonId() == null) throw invalid();
        var result = gates.evaluate(projectId, principal.getName(), gateId, command.comparisonId());
        return ResponseEntity.created(URI.create("/api/v1/projects/" + projectId
                        + "/quality-gate-evaluations/" + result.id()))
                .cacheControl(CacheControl.noStore()).body(result);
    }

    @GetMapping("/quality-gate-evaluations/{evaluationId}")
    public ResponseEntity<?> getEvaluation(@PathVariable String projectId,
                                           @PathVariable UUID evaluationId, Principal principal) {
        read(principal, projectId);
        return ok(gates.getEvaluation(projectId, evaluationId)
                .orElseThrow(QualityGateController::notFound));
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
        return new EvaluationException(404, "RESOURCE_NOT_FOUND", "Quality gate resource was not found");
    }

    public record EvaluateGate(UUID comparisonId) { }
    public record Items<T>(java.util.List<T> items) { public Items { items = java.util.List.copyOf(items); } }
}
