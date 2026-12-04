package com.acdiorr.buildpilot.config;

import com.acdiorr.buildpilot.service.NormativeAccess;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.*;

/** Reject unauthorized catalog mutations before parsing an uploaded document or JSON body. */
@Component
@RequiredArgsConstructor
public class NormativeAdminFilter extends OncePerRequestFilter {
    private final NormativeAccess access;
    private final ObjectMapper json;
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,
        FilterChain chain) throws ServletException,IOException {
        String path=request.getRequestURI().substring(request.getContextPath().length());
        boolean mutation=Set.of("POST","PUT","PATCH","DELETE").contains(request.getMethod());
        boolean catalog=path.startsWith("/api/v1/normative/documents") || path.startsWith("/api/v1/normative/profiles");
        if (mutation && catalog) {
            if (!access.canManage(request)) {
                response.setStatus(403);response.setContentType("application/json");
                response.getWriter().write(json.writeValueAsString(Map.of("status",403,"message","Administrar el catálogo requiere permiso de normativa.")));
                return;
            }
            if (request.getContentLengthLong()>12L*1024*1024) {
                response.setStatus(413);response.setContentType("application/json");
                response.getWriter().write(json.writeValueAsString(Map.of("status",413,"message","La solicitud excede 12 MiB; el archivo admite hasta 8 MiB.")));
                return;
            }
        }
        chain.doFilter(request,response);
    }
}
