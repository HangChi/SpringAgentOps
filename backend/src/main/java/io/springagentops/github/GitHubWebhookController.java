package io.springagentops.github;

import java.io.IOException;
import java.util.Arrays;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/github/webhooks")
@ConditionalOnBean(GitHubWebhookReceiver.class)
public final class GitHubWebhookController {
    private final GitHubWebhookReceiver receiver;
    private final GitHubAppProperties properties;

    public GitHubWebhookController(
            GitHubWebhookReceiver receiver, GitHubAppProperties properties) {
        this.receiver = receiver;
        this.properties = properties;
    }

    @PostMapping
    public ResponseEntity<GitHubWebhookReceiver.Receipt> receive(
            @RequestHeader(value = "X-GitHub-Delivery", required = false) String deliveryId,
            @RequestHeader(value = "X-GitHub-Event", required = false) String event,
            @RequestHeader(value = "X-Hub-Signature-256", required = false) String signature,
            HttpServletRequest request) {
        byte[] body = body(request);
        GitHubWebhookReceiver.Receipt receipt = receiver.receive(new GitHubWebhookReceiver.Request(
                request.getContentType(), deliveryId, event, signature, body,
                request.getRemoteAddr()));
        int status = receipt.status() == GitHubWebhookReceiver.Status.DUPLICATE ? 200 : 202;
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(receipt);
    }

    private byte[] body(HttpServletRequest request) {
        try {
            byte[] value = request.getInputStream().readNBytes(properties.maxBodyBytes() + 1);
            if (value.length > properties.maxBodyBytes()) {
                throw new GitHubAppException(413, "WEBHOOK_BODY_TOO_LARGE",
                        "webhook body exceeds the configured limit");
            }
            return Arrays.copyOf(value, value.length);
        } catch (GitHubAppException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new GitHubAppException(400, "WEBHOOK_BODY_UNREADABLE",
                    "unable to read webhook request body");
        }
    }
}
