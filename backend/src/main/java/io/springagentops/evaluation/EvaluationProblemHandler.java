package io.springagentops.evaluation;

import java.net.URI;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {
        EvaluationController.class, BaselineComparisonController.class, QualityGateController.class
})
public final class EvaluationProblemHandler {
    @ExceptionHandler(EvaluationException.class)
    public ResponseEntity<Problem> evaluation(EvaluationException exception) {
        return response(exception.status(), exception.code(), exception.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Problem> malformed(HttpMessageNotReadableException exception) {
        return response(400, "INVALID_REQUEST", "Request JSON is malformed or has invalid field values");
    }

    private ResponseEntity<Problem> response(int status, String code, String message) {
        Problem body = new Problem(URI.create("urn:spring-agentops:problem:" + code.toLowerCase()),
                status, code, message);
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON).body(body);
    }

    public record Problem(URI type, int status, String code, String message) { }
}
