package io.springagentops.dataset;

import java.security.Principal;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import io.springagentops.dataset.DatasetManagement.CopyDataset;
import io.springagentops.dataset.DatasetManagement.CreateDataset;
import io.springagentops.dataset.DatasetManagement.DatasetFilters;
import io.springagentops.dataset.DatasetManagement.DatasetPage;
import io.springagentops.dataset.DatasetManagement.DatasetStatus;
import io.springagentops.dataset.DatasetManagement.UpdateDataset;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/datasets")
public final class DatasetController {

    private static final MediaType JSONL = MediaType.parseMediaType(
            "application/x-ndjson;version=1;charset=UTF-8");

    private final DatasetManagement datasets;
    private final DatasetProjectAuthorizer authorizer;

    public DatasetController(DatasetManagement datasets, DatasetProjectAuthorizer authorizer) {
        this.datasets = datasets;
        this.authorizer = authorizer;
    }

    @PostMapping
    public ResponseEntity<?> create(
            @PathVariable String projectId,
            @RequestBody CreateDataset command,
            Principal principal) {
        write(principal, projectId);
        DatasetManagement.DatasetSummary created = datasets.create(
                projectId, principal.getName(), command);
        return ResponseEntity.created(java.net.URI.create(
                        "/api/v1/projects/" + projectId + "/datasets/" + created.id()))
                .cacheControl(CacheControl.noStore()).body(created);
    }

    @GetMapping
    public ResponseEntity<DatasetPage> list(
            @PathVariable String projectId,
            @RequestParam(required = false) String query,
            @RequestParam(required = false) DatasetStatus status,
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "false") boolean includeArchived,
            Principal principal) {
        read(principal, projectId);
        DatasetStatus effectiveStatus = status != null ? status
                : includeArchived ? null : DatasetStatus.ACTIVE;
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(datasets.list(projectId,
                        new DatasetFilters(query, effectiveStatus, limit, cursor)));
    }

    @GetMapping("/{datasetId}")
    public ResponseEntity<?> find(
            @PathVariable String projectId,
            @PathVariable UUID datasetId,
            Principal principal) {
        read(principal, projectId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(datasets.find(projectId, datasetId).orElseThrow(DatasetController::notFound));
    }

    @PatchMapping("/{datasetId}")
    public ResponseEntity<?> update(
            @PathVariable String projectId,
            @PathVariable UUID datasetId,
            @RequestBody UpdateDataset command,
            Principal principal) {
        write(principal, projectId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(datasets.update(projectId, principal.getName(), datasetId, command));
    }

    @PostMapping("/{datasetId}/archive")
    public ResponseEntity<?> archive(
            @PathVariable String projectId,
            @PathVariable UUID datasetId,
            Principal principal) {
        write(principal, projectId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(datasets.archive(projectId, principal.getName(), datasetId));
    }

    @PostMapping("/{datasetId}/copy")
    public ResponseEntity<?> copy(
            @PathVariable String projectId,
            @PathVariable UUID datasetId,
            @RequestBody CopyDataset command,
            Principal principal) {
        write(principal, projectId);
        DatasetManagement.DatasetSummary copy = datasets.copy(
                projectId, principal.getName(), datasetId, command);
        return ResponseEntity.created(java.net.URI.create(
                        "/api/v1/projects/" + projectId + "/datasets/" + copy.id()))
                .cacheControl(CacheControl.noStore()).body(copy);
    }

    @PostMapping(value = "/{datasetId}/versions/import", consumes = "application/x-ndjson")
    public ResponseEntity<?> importVersion(
            @PathVariable String projectId,
            @PathVariable UUID datasetId,
            @RequestHeader("Idempotency-Key") String importKey,
            HttpServletRequest request,
            Principal principal) {
        write(principal, projectId);
        jsonlV1(request.getContentType());
        DatasetManagement.Version version = datasets.importVersion(
                projectId, principal.getName(), datasetId, importKey, body(request));
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(version);
    }

    @PutMapping(value = "/{datasetId}/versions/{versionNumber}/cases",
            consumes = "application/x-ndjson")
    public ResponseEntity<?> replaceDraft(
            @PathVariable String projectId,
            @PathVariable UUID datasetId,
            @PathVariable int versionNumber,
            HttpServletRequest request,
            Principal principal) {
        write(principal, projectId);
        jsonlV1(request.getContentType());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                datasets.replaceDraft(projectId, principal.getName(), datasetId, versionNumber, body(request)));
    }

    @PostMapping("/{datasetId}/versions/{versionNumber}/publish")
    public ResponseEntity<?> publish(
            @PathVariable String projectId,
            @PathVariable UUID datasetId,
            @PathVariable int versionNumber,
            Principal principal) {
        write(principal, projectId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                datasets.publish(projectId, principal.getName(), datasetId, versionNumber));
    }

    @GetMapping("/{datasetId}/versions")
    public ResponseEntity<?> versions(
            @PathVariable String projectId,
            @PathVariable UUID datasetId,
            Principal principal) {
        read(principal, projectId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(
                java.util.Map.of("items", datasets.listVersions(projectId, datasetId)));
    }

    @GetMapping(value = "/{datasetId}/versions/{versionNumber}/export", produces = "application/x-ndjson")
    public ResponseEntity<byte[]> export(
            @PathVariable String projectId,
            @PathVariable UUID datasetId,
            @PathVariable int versionNumber,
            Principal principal) {
        read(principal, projectId);
        return ResponseEntity.ok()
                .contentType(JSONL)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=dataset-" + datasetId + "-v" + versionNumber + ".jsonl")
                .cacheControl(CacheControl.noStore())
                .body(datasets.exportVersion(projectId, datasetId, versionNumber));
    }

    private void read(Principal principal, String projectId) {
        if (!authorizer.canRead(principal, projectId)) {
            throw notFound();
        }
    }

    private void write(Principal principal, String projectId) {
        if (!authorizer.canWrite(principal, projectId)) {
            throw notFound();
        }
    }

    private static DatasetException notFound() {
        return new DatasetException(404, "RESOURCE_NOT_FOUND", "Dataset resource was not found");
    }

    private static void jsonlV1(String value) {
        MediaType type;
        try {
            type = MediaType.parseMediaType(value == null ? "" : value);
        }
        catch (RuntimeException exception) {
            throw new DatasetException(415, "UNSUPPORTED_VERSION", "JSONL format version 1 is required");
        }
        if (!"application".equals(type.getType())
                || !"x-ndjson".equals(type.getSubtype())
                || !"1".equals(type.getParameter("version"))) {
            throw new DatasetException(415, "UNSUPPORTED_VERSION", "JSONL format version 1 is required");
        }
    }

    private static java.io.InputStream body(HttpServletRequest request) {
        try {
            return request.getInputStream();
        }
        catch (java.io.IOException exception) {
            throw new DatasetException(400, "INVALID_JSONL", "Unable to read JSONL request");
        }
    }
}
