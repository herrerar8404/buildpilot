package com.acdiorr.buildpilot.access;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Collaboration implements UserDetailsService {
    public enum Role { OWNER, EDITOR, CONSULTA }
    public record Membership(String username, Role role) {}
    public record Audit(long id, String actor, String action, String resource, OffsetDateTime occurredAt) {}

    private final JdbcTemplate db;
    private final PasswordEncoder passwords;
    private final boolean enabled;

    public Collaboration(JdbcTemplate db, PasswordEncoder passwords,
                         @Value("${buildpilot.collaboration.enabled:false}") boolean enabled) {
        this.db = db;
        this.passwords = passwords;
        this.enabled = enabled;
    }

    public boolean enabled() { return enabled; }

    public String currentUsername() {
        var actor = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return enabled && actor != null && actor.isAuthenticated()
            && !(actor instanceof org.springframework.security.authentication.AnonymousAuthenticationToken) ? actor.getName() : null;
    }

    public void auditCurrent(long projectId, String action, String resource) {
        String actor = currentUsername();
        if (actor != null) audit(projectId, actor, action, resource);
    }

    @Override
    public UserDetails loadUserByUsername(String name) {
        return db.query("SELECT username, password_hash, owner FROM app_accounts WHERE username = ?",
            (rs, row) -> User.withUsername(rs.getString("username")).password(rs.getString("password_hash"))
                .roles(rs.getBoolean("owner") ? "OWNER" : "COLLABORATOR").build(), normalize(name))
            .stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Cuenta no disponible"));
    }

    public boolean owner(Authentication actor) {
        return actor != null && actor.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_OWNER"));
    }

    public Set<Long> assignments(String username) {
        return Set.copyOf(db.queryForList("SELECT project_id FROM project_memberships WHERE username = ?", Long.class, username));
    }

    public Role role(Authentication actor, long projectId) {
        if (owner(actor)) return Role.OWNER;
        return db.query("SELECT role FROM project_memberships WHERE project_id = ? AND username = ?",
            (rs, row) -> Role.valueOf(rs.getString(1)), projectId, actor.getName()).stream().findFirst().orElse(null);
    }

    public List<String> accounts() {
        return db.queryForList("SELECT username FROM app_accounts WHERE NOT owner ORDER BY username", String.class);
    }

    @Transactional
    public void createAccount(String name, String password, String actor) {
        String username = validUsername(name);
        validatePassword(password);
        int created = db.update("INSERT INTO app_accounts (username, password_hash) VALUES (?, ?) ON CONFLICT DO NOTHING",
            username, passwords.encode(password));
        if (created == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "La cuenta ya existe.");
        audit(null, actor, "CREATE_ACCOUNT", username);
    }

    public void provisionOwner(String name, String password) {
        if (!enabled || Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS (SELECT 1 FROM app_accounts WHERE owner)", Boolean.class))) return;
        String username = validUsername(name);
        validatePassword(password);
        db.update("INSERT INTO app_accounts (username, password_hash, owner) VALUES (?, ?, TRUE) ON CONFLICT DO NOTHING",
            username, passwords.encode(password));
        if (!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS (SELECT 1 FROM app_accounts WHERE owner)", Boolean.class))) {
            throw new IllegalStateException("No se pudo crear la cuenta propietaria.");
        }
    }

    public List<Membership> members(long projectId) {
        return db.query("SELECT username, role FROM project_memberships WHERE project_id = ? ORDER BY username",
            (rs, row) -> new Membership(rs.getString(1), Role.valueOf(rs.getString(2))), projectId);
    }

    @Transactional
    public void assign(long projectId, String username, Role role, String actor) {
        String account = validUsername(username);
        if (role == null || role == Role.OWNER) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selecciona Editor o Consulta.");
        int affected = db.update("""
            INSERT INTO project_memberships (project_id, username, role)
            SELECT p.id, a.username, ? FROM projects p CROSS JOIN app_accounts a
            WHERE p.id = ? AND a.username = ? AND NOT a.owner
            ON CONFLICT (project_id, username) DO UPDATE SET role = EXCLUDED.role
            """, role.name(), projectId, account);
        if (affected == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Proyecto o colaborador no disponible.");
        audit(projectId, actor, "ASSIGN_" + role, account);
    }

    @Transactional
    public void revoke(long projectId, String username, String actor) {
        String account = validUsername(username);
        if (db.update("DELETE FROM project_memberships WHERE project_id = ? AND username = ?", projectId, account) > 0)
            audit(projectId, actor, "REVOKE_ACCESS", account);
    }

    public void changePassword(String actor, String previous, String next) {
        validatePassword(next);
        String current = loadUserByUsername(actor).getPassword();
        if (previous == null || previous.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72 || !passwords.matches(previous, current))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La contraseña actual es incorrecta.");
        if (db.update("UPDATE app_accounts SET password_hash = ? WHERE username = ? AND password_hash = ?",
            passwords.encode(next), actor, current) == 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La cuenta cambió. Vuelve a iniciar sesión.");
    }

    public void audit(Long projectId, String actor, String action, String resource) {
        db.update("INSERT INTO collaboration_audit (project_id, actor, action, resource) VALUES (?, ?, ?, ?)",
            projectId, actor, action, resource);
    }

    public List<Audit> audit(long projectId) {
        return db.query("""
            SELECT id, actor, action, resource, occurred_at FROM collaboration_audit
            WHERE project_id = ? ORDER BY id DESC LIMIT 100
            """, (rs, row) -> new Audit(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getObject(5, OffsetDateTime.class)), projectId);
    }

    private static String normalize(String name) { return name == null ? "" : name.trim().toLowerCase(Locale.ROOT); }

    private static String validUsername(String name) {
        String username = normalize(name);
        if (!username.matches("[a-z0-9][a-z0-9._@+-]{2,79}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Usa entre 3 y 80 caracteres para la cuenta.");
        return username;
    }

    private static void validatePassword(String password) {
        if (password == null || password.length() < 12 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Usa una contraseña de al menos 12 caracteres y hasta 72 bytes.");
    }
}
