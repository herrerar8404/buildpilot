package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.exception.NormativeAccessException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Temporary local catalog administration; this never grants professional review authority. */
@Component
public class NormativeAccess {
    private final String token;
    private final String localIdentity;
    public NormativeAccess(@Value("${buildpilot.normative.admin-token:}") String token,
                           @Value("${buildpilot.normative.admin-identity:}") String localIdentity) {
        this.token = token;
        this.localIdentity = localIdentity;
    }
    private Authentication authentication() {
        return SecurityContextHolder.getContext().getAuthentication();
    }
    private boolean role(String role) {
        var auth = authentication();
        return auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)
            && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(role));
    }
    public boolean configured() { return token.length() >= 24 && !localIdentity.isBlank(); }
    public boolean canManage(HttpServletRequest request) {
        if (role("ROLE_NORMATIVE_ADMIN")) return true;
        String supplied = request.getHeader("X-Normative-Admin-Token");
        return configured() && supplied != null && MessageDigest.isEqual(
            token.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8));
    }
    public String requireAdmin(HttpServletRequest request) {
        if (!canManage(request)) throw new NormativeAccessException(
            "Administrar documentos o perfiles requiere permiso de normativa. Configura el acceso local o una cuenta autorizada.");
        return role("ROLE_NORMATIVE_ADMIN") ? authentication().getName() : localIdentity;
    }
    public void requireReviewer() {
        if (!role("ROLE_STRUCTURAL_REVIEWER")) throw new NormativeAccessException(
            "La aprobación profesional requiere identidad y permiso de revisor estructural. La clave local de catálogo no concede ese permiso.");
    }
}
