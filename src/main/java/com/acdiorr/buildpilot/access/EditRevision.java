package com.acdiorr.buildpilot.access;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

public final class EditRevision {
    private EditRevision() {}

    // Call while holding the existing project or room write lock.
    public static void check(Long expected, long current) {
        var actor = SecurityContextHolder.getContext().getAuthentication();
        if (expected == null && actor != null && actor.isAuthenticated() && !(actor instanceof AnonymousAuthenticationToken))
            throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED, "Abre la versión vigente antes de guardar.");
        if (expected != null && expected != current)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Otro cambio se guardó antes. Cierra y vuelve a abrir el editor para revisar la versión vigente.");
    }
}
