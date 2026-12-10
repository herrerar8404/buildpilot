package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.repository.*;
import com.acdiorr.buildpilot.exception.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Acquire before room/entity reads: shared components can move between rooms. */
@Component @RequiredArgsConstructor
public class ProjectMutationLock {
    private final RoomRepository rooms;
    private final ProjectRepository projects;
    public void lockProjectForRoom(Long roomId) {
        Long projectId = rooms.findProjectIdById(roomId).orElseThrow(() -> new RoomNotFoundException(roomId));
        lockProject(projectId);
    }

    public void lockProject(Long projectId) {
        projects.findLockedById(projectId).orElseThrow(() -> new ProjectNotFoundException(projectId));
    }
}
