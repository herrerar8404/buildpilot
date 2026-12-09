package com.acdiorr.buildpilot.access;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/session")
public class SessionController {
    public record Session(boolean enabled, String username, boolean owner, String csrf) {}
    public record Credentials(String username, String password) {}
    public record PasswordChange(String previous, String next) {}

    private final Collaboration collaboration;
    private final HttpSessionSecurityContextRepository sessions;
    private final DaoAuthenticationProvider authentication;

    public SessionController(Collaboration collaboration, HttpSessionSecurityContextRepository sessions,
                             PasswordEncoder passwords) {
        this.collaboration = collaboration;
        this.sessions = sessions;
        authentication = new DaoAuthenticationProvider(collaboration);
        authentication.setPasswordEncoder(passwords);
    }

    @GetMapping
    public Session session(Authentication actor, HttpServletRequest request) {
        if (!collaboration.enabled()) return new Session(false, null, false, null);
        String username = actor == null || actor instanceof AnonymousAuthenticationToken ? null : actor.getName();
        CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        return new Session(true, username, collaboration.owner(actor), token.getToken());
    }

    @PostMapping("/login")
    public ResponseEntity<Void> login(@RequestBody Credentials input, HttpServletRequest request, HttpServletResponse response) {
        requireEnabled();
        if (input.username() == null || input.password() == null ||
            input.username().length() > 80 || input.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciales incorrectas.");
        try {
            var actor = authentication.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(input.username(), input.password()));
            if (actor instanceof org.springframework.security.core.CredentialsContainer credentials) credentials.eraseCredentials();
            // Discard both the pre-authentication session and its CSRF token.
            if (request.getSession(false) != null) request.getSession(false).invalidate();
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(actor);
            SecurityContextHolder.setContext(context);
            sessions.saveContext(context, request, response);
            return ResponseEntity.noContent().build();
        } catch (BadCredentialsException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciales incorrectas.");
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        requireEnabled();
        if (request.getSession(false) != null) request.getSession(false).invalidate();
        SecurityContextHolder.clearContext();
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/password")
    public ResponseEntity<Void> password(@RequestBody PasswordChange change, Authentication actor, HttpServletRequest request) {
        requireEnabled();
        collaboration.changePassword(actor.getName(), change.previous(), change.next());
        return logout(request);
    }

    private void requireEnabled() {
        if (!collaboration.enabled()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
