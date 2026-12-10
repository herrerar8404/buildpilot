package com.acdiorr.buildpilot.access;

import com.acdiorr.buildpilot.access.Collaboration.Role;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

@Component
public class ProjectAccess implements HandlerInterceptor {
    private static final String ROOT = "/api/v1/";
    private static final String AUDIT = ProjectAccess.class.getName() + ".audit";
    private static final Set<String> CATALOGS = Set.of("materials", "construction-templates", "template-materials",
        "recipes", "recipe-resources", "normative", "commercial-owner");
    private final Collaboration collaboration;
    private final JdbcTemplate db;

    private record Change(long project, String actor, String action, String resource) {}

    public ProjectAccess(Collaboration collaboration, JdbcTemplate db) {
        this.collaboration = collaboration;
        this.db = db;
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!collaboration.enabled()) return true;
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (pattern == null || !pattern.toString().startsWith(ROOT)) return reject(response, HttpStatus.FORBIDDEN);
        String path = pattern.toString().substring(ROOT.length());
        String collection = path.split("/", 2)[0];
        if (collection.equals("session")) return true;
        if (!(request.getUserPrincipal() instanceof Authentication actor)) return reject(response, HttpStatus.UNAUTHORIZED);
        response.setHeader("Cache-Control", "no-store");
        boolean read = Set.of("GET", "HEAD").contains(request.getMethod())
            || ("POST".equals(request.getMethod()) && "projects/{projectId}/quotation-review".equals(path));
        boolean owner = collaboration.owner(actor);
        if (collection.equals("collaborators")) return owner || reject(response, HttpStatus.FORBIDDEN);
        if (CATALOGS.contains(collection)) {
            return owner || (read && !path.startsWith("normative/audit/")) || reject(response, HttpStatus.FORBIDDEN);
        }
        if (path.equals("projects")) return read || owner || reject(response, HttpStatus.FORBIDDEN);

        Map<String, String> ids = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        Long projectId = projectId(collection, ids);
        if (projectId == null) return reject(response, HttpStatus.NOT_FOUND);
        Role role = collaboration.role(actor, projectId);
        if (role == null) return reject(response, HttpStatus.NOT_FOUND);
        if (ownerOnly(path, request.getMethod(), read) && !owner) return reject(response, HttpStatus.FORBIDDEN);
        if (!read && role == Role.CONSULTA) return reject(response, HttpStatus.FORBIDDEN);

        if (!read && !path.contains("/collaborators") && !path.endsWith("/preview") && !path.endsWith("-preview")
            && !path.endsWith("/quotation-versions") && !path.contains("/payments")) {
            request.setAttribute(AUDIT, new Change(projectId, actor.getName(), request.getMethod(), request.getRequestURI()));
        }
        return true;
    }

    private boolean ownerOnly(String path, String method, boolean read) {
        if (path.endsWith("/collaborators") || path.contains("/collaborators/") || path.endsWith("/collaboration-audit")) return true;
        if (read) return false;
        return (path.equals("projects/{id}") && method.equals("DELETE"))
            || path.endsWith("/quotation-versions") || path.contains("/payments")
            || (path.endsWith("/commercial-finance") && method.equals("PUT"));
    }

    private Long projectId(String collection, Map<String, String> ids) {
        if (ids == null) return null;
        String id = switch (collection) {
            case "projects" -> ids.getOrDefault("projectId", ids.get("id"));
            case "rooms" -> ids.getOrDefault("roomId", ids.get("id"));
            case "construction-elements" -> ids.getOrDefault("constructionElementId", ids.get("id"));
            case "element-materials", "quotations" -> ids.get("id");
            default -> null;
        };
        if (id == null || !id.matches("[0-9]{1,19}")) return null;
        long value;
        try { value = Long.parseLong(id); }
        catch (NumberFormatException ex) { return null; }
        String sql = switch (collection) {
            case "projects" -> "SELECT id FROM projects WHERE id = ?";
            case "rooms" -> "SELECT project_id FROM rooms WHERE id = ?";
            case "construction-elements" -> """
                SELECT coalesce(r.project_id,l.project_id) FROM construction_elements e
                LEFT JOIN rooms r ON e.room_id=r.id LEFT JOIN project_levels l ON e.exterior_level_id=l.id WHERE e.id=?
                """;
            case "element-materials" -> """
                SELECT coalesce(r.project_id,l.project_id) FROM element_materials m JOIN construction_elements e ON m.construction_element_id=e.id
                LEFT JOIN rooms r ON e.room_id=r.id LEFT JOIN project_levels l ON e.exterior_level_id=l.id WHERE m.id=?
                """;
            case "quotations" -> "SELECT project_id FROM quotations WHERE id = ?";
            default -> throw new IllegalStateException("Recurso sin resolución de proyecto.");
        };
        return db.query(sql, (rs, row) -> rs.getLong(1), value).stream().findFirst().orElse(null);
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if (ex == null && response.getStatus() >= 200 && response.getStatus() < 300
            && request.getAttribute(AUDIT) instanceof Change change) {
            collaboration.audit(change.project(), change.actor(), change.action(), change.resource());
        }
    }

    private boolean reject(HttpServletResponse response, HttpStatus status) throws java.io.IOException {
        response.setStatus(status.value());
        response.setContentType("application/json");
        String message = status == HttpStatus.NOT_FOUND ? "Proyecto o recurso no disponible." : "Tu cuenta no tiene permiso para esta acción.";
        response.getWriter().write("{\"message\":\"" + message + "\"}");
        return false;
    }
}
