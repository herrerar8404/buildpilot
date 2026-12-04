package com.acdiorr.buildpilot.repository;

import com.acdiorr.buildpilot.entity.Project;
import com.acdiorr.buildpilot.entity.enums.ProjectStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProjectRepository extends JpaRepository<Project, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select p from Project p where p.id = :id")
    java.util.Optional<Project> findLockedById(@org.springframework.data.repository.query.Param("id") Long id);

    @org.springframework.data.jpa.repository.Query(value="select exists(select 1 from quotation_versions where project_id=:id)",nativeQuery=true)
    boolean hasCommercialVersions(@org.springframework.data.repository.query.Param("id") Long id);

    List<Project> findByStatus(ProjectStatus status);

    List<Project> findByClientNameContainingIgnoreCase(String clientName);

    boolean existsByProjectName(String projectName);
}

