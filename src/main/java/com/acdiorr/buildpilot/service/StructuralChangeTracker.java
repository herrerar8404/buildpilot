package com.acdiorr.buildpilot.service;
import com.acdiorr.buildpilot.entity.Project;
import com.acdiorr.buildpilot.repository.ProjectRepository;
import com.acdiorr.buildpilot.exception.ProjectNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
/** Invoked inside the existing project-locked write transaction; failed edits roll back the epoch. */
@Component @RequiredArgsConstructor
public class StructuralChangeTracker {
 private final ProjectRepository projects;
 public void changed(Project project){project.setStructuralEpoch(Math.addExact(project.getStructuralEpoch(),1L));}
 public void changed(Long projectId){changed(projects.findById(projectId).orElseThrow(()->new ProjectNotFoundException(projectId)));}
}
