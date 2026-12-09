package com.acdiorr.buildpilot.access;

import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
class CollaborationRoutes implements WebMvcConfigurer {
    private final ProjectAccess access;

    CollaborationRoutes(ProjectAccess access) { this.access = access; }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(access).addPathPatterns("/api/v1/**");
    }
}

@RestController
@RequestMapping("/api/v1")
class CollaborationController {
    public record RoleAssignment(Collaboration.Role role) {}
    private final Collaboration collaboration;

    CollaborationController(Collaboration collaboration) { this.collaboration = collaboration; }

    @GetMapping("/collaborators")
    List<String> accounts(Authentication actor) {
        requireOwner(actor);
        return collaboration.accounts();
    }

    @PostMapping("/collaborators")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void create(@RequestBody SessionController.Credentials input, Authentication actor) {
        requireOwner(actor);
        collaboration.createAccount(input.username(), input.password(), actor.getName());
    }

    @GetMapping("/projects/{projectId}/my-access")
    java.util.Map<String, String> myAccess(@PathVariable long projectId, Authentication actor) {
        if (!collaboration.enabled()) return java.util.Map.of("role", "OWNER");
        var role = collaboration.role(actor, projectId);
        if (role == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return java.util.Map.of("role", role.name());
    }

    @GetMapping("/projects/{projectId}/collaborators")
    List<Collaboration.Membership> members(@PathVariable long projectId, Authentication actor) {
        requireOwner(actor);
        return collaboration.members(projectId);
    }

    @PutMapping("/projects/{projectId}/collaborators/{username}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void assign(@PathVariable long projectId, @PathVariable String username, @RequestBody RoleAssignment assignment, Authentication actor) {
        requireOwner(actor);
        collaboration.assign(projectId, username, assignment.role(), actor.getName());
    }

    @DeleteMapping("/projects/{projectId}/collaborators/{username}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@PathVariable long projectId, @PathVariable String username, Authentication actor) {
        requireOwner(actor);
        collaboration.revoke(projectId, username, actor.getName());
    }

    @GetMapping("/projects/{projectId}/collaboration-audit")
    List<Collaboration.Audit> audit(@PathVariable long projectId, Authentication actor) {
        requireOwner(actor);
        return collaboration.audit(projectId);
    }

    private void requireOwner(Authentication actor) {
        if (!collaboration.enabled() || !collaboration.owner(actor)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
}
