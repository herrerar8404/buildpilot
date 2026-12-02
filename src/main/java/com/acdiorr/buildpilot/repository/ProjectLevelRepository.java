package com.acdiorr.buildpilot.repository;

import com.acdiorr.buildpilot.entity.ProjectLevel;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface ProjectLevelRepository extends JpaRepository<ProjectLevel, Long> {
    List<ProjectLevel> findByProjectIdOrderByLevelIndexAsc(Long projectId);
    Optional<ProjectLevel> findByIdAndProjectId(Long id, Long projectId);
}
