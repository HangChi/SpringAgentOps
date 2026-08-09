package io.springagentops.overview;

import java.security.Principal;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import io.springagentops.trace.query.ProjectAccessAuthorizer;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectSlug}/overview")
public final class ProjectOverviewController {
    private static final Duration DEFAULT_WINDOW = Duration.ofHours(24);
    private static final Duration MAX_WINDOW = Duration.ofDays(31);

    private final ProjectOverviewQuery overview;
    private final ProjectAccessAuthorizer authorizer;
    private final Clock clock;

    public ProjectOverviewController(ProjectOverviewQuery overview, ProjectAccessAuthorizer authorizer, Clock clock) {
        this.overview = overview;
        this.authorizer = authorizer;
        this.clock = clock;
    }

    @GetMapping
    public ResponseEntity<?> get(
            @PathVariable String projectSlug,
            @RequestParam(defaultValue = "PT24H") String window,
            Principal principal) {
        String requestId = UUID.randomUUID().toString();
        if (!authorized(principal, projectSlug)) {
            return problem(404, "RESOURCE_NOT_FOUND", "The requested resource was not found", requestId);
        }
        try {
            Duration duration = Duration.parse(window);
            if (duration.isZero() || duration.isNegative() || duration.compareTo(MAX_WINDOW) > 0) {
                throw new IllegalArgumentException("window must be between PT0S and P31D");
            }
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .header("X-Request-Id", requestId)
                    .body(overview.load(projectSlug, duration, clock.instant()));
        }
        catch (IllegalArgumentException exception) {
            return problem(400, "INVALID_WINDOW", "window must be a positive ISO-8601 duration up to P31D",
                    requestId);
        }
        catch (RuntimeException exception) {
            return problem(503, "OVERVIEW_UNAVAILABLE", "Project overview is temporarily unavailable", requestId);
        }
    }

    private boolean authorized(Principal principal, String projectSlug) {
        try {
            return principal != null && authorizer.canRead(principal, projectSlug);
        }
        catch (RuntimeException exception) {
            return false;
        }
    }

    private static ResponseEntity<?> problem(int status, String code, String message, String requestId) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .cacheControl(CacheControl.noStore()).header("X-Request-Id", requestId)
                .body(new Problem("about:blank", status == 404 ? "Not Found" : "Overview Error",
                        status, code, message, requestId, List.of()));
    }

    private record Problem(String type, String title, int status, String code, String message,
                           String requestId, List<FieldError> fields) {
    }

    private record FieldError(String path, String message) {
    }
}
