package io.springagentops.dataset;

import java.net.URI;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = DatasetController.class)
public final class DatasetProblemHandler {

    @ExceptionHandler(DatasetException.class)
    public ResponseEntity<Problem> datasetProblem(DatasetException exception) {
        Problem problem = new Problem(
                URI.create("urn:spring-agentops:problem:" + exception.code().toLowerCase()),
                exception.status(), exception.code(), exception.getMessage(),
                exception.errors(), exception.totalErrors());
        return ResponseEntity.status(exception.status())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }

    public record Problem(
            URI type,
            int status,
            String code,
            String message,
            List<DatasetJsonlCodec.LineError> errors,
            int totalErrors) {
        public Problem { errors = List.copyOf(errors); }
    }
}
