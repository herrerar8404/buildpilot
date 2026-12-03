package com.acdiorr.buildpilot.exception;
public class HorizontalSurfaceNotFoundException extends RuntimeException {
    public HorizontalSurfaceNotFoundException(Long id) { super("Superficie física no encontrada: " + id); }
}
