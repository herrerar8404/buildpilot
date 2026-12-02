package com.acdiorr.buildpilot.exception;

public class ProjectLevelNotFoundException extends RuntimeException {
    public ProjectLevelNotFoundException(Long id) { super("Level not found in this project: " + id); }
}
