package com.acdiorr.buildpilot.exception;
public class PhysicalWallNotFoundException extends RuntimeException {
    public PhysicalWallNotFoundException(Long id) { super("Wall or opening not found in this room: " + id); }
}
