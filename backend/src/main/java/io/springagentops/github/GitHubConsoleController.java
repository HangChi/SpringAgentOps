package io.springagentops.github;

import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/github")
public final class GitHubConsoleController {
    private final GitHubConsoleQuery query; private final GitHubRepositoryManagement repositories; private final PrCheckStore checks; private final GitHubProjectAuthorizer authorizer; private final ObjectProvider<GitHubPrivateKeyProvider> keys; private final ObjectProvider<GitHubWebhookSecretProvider> webhooks;
    public GitHubConsoleController(GitHubConsoleQuery query,GitHubRepositoryManagement repositories,PrCheckStore checks,GitHubProjectAuthorizer authorizer,ObjectProvider<GitHubPrivateKeyProvider> keys,ObjectProvider<GitHubWebhookSecretProvider> webhooks){this.query=query;this.repositories=repositories;this.checks=checks;this.authorizer=authorizer;this.keys=keys;this.webhooks=webhooks;}
    @GetMapping("/status") public ResponseEntity<?> status(@PathVariable String projectId,Principal principal){read(principal,projectId);return ok(new Status(keys.getIfAvailable()!=null,webhooks.getIfAvailable()!=null,query.installations(50),query.repositories(projectId,50),query.checks(projectId,50)));}
    @GetMapping("/installations") public ResponseEntity<?> installations(@PathVariable String projectId,@RequestParam(defaultValue="50")int limit,Principal principal){read(principal,projectId);return ok(new Items<>(query.installations(limit)));}
    @GetMapping("/repositories") public ResponseEntity<?> repositories(@PathVariable String projectId,@RequestParam(defaultValue="50")int limit,Principal principal){read(principal,projectId);return ok(new Items<>(query.repositories(projectId,limit)));}
    @GetMapping("/checks") public ResponseEntity<?> checks(@PathVariable String projectId,@RequestParam(defaultValue="50")int limit,Principal principal){read(principal,projectId);return ok(new Items<>(query.checks(projectId,limit)));}
    @PutMapping("/repositories/{nodeId}/configuration") public ResponseEntity<?> configure(@PathVariable String projectId,@PathVariable String nodeId,@RequestBody Configuration command,Principal principal){write(principal,projectId);repositories.bind(projectId,principal.getName(),nodeId,command.installationId());var current=checks.configuration(nodeId);long version=current.map(PrCheckConfiguration::version).orElse(0L)+1;UUID id=current.map(PrCheckConfiguration::id).orElseGet(UUID::randomUUID);var saved=new PrCheckConfiguration(id,projectId,nodeId,command.suiteId(),command.suiteName(),command.baseBranch()==null?"main":command.baseBranch(),command.includePaths(),command.excludePaths(),command.baselineChannel()==null?"main":command.baselineChannel(),command.gateId(),command.gateVersion(),command.enabled(),version);checks.saveConfiguration(saved);return ok(saved);}
    private ResponseEntity<?>ok(Object body){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);}private void read(Principal p,String id){if(!authorizer.canRead(p,id))throw notFound();}private void write(Principal p,String id){if(!authorizer.canWrite(p,id))throw notFound();}private static GitHubAppException notFound(){return new GitHubAppException(404,"RESOURCE_NOT_FOUND","GitHub resource was not found");}
    public record Status(boolean appConfigured,boolean webhookConfigured,List<GitHubConsoleQuery.InstallationSummary>installations,List<GitHubConsoleQuery.RepositorySummary>repositories,List<GitHubConsoleQuery.CheckSummary>recentChecks){}
    public record Items<T>(List<T>items){public Items{items=List.copyOf(items);}}
    public record Configuration(long installationId,UUID suiteId,String suiteName,String baseBranch,List<String>includePaths,List<String>excludePaths,String baselineChannel,UUID gateId,long gateVersion,boolean enabled){public Configuration{includePaths=includePaths==null?List.of():List.copyOf(includePaths);excludePaths=excludePaths==null?List.of():List.copyOf(excludePaths);}}
}
