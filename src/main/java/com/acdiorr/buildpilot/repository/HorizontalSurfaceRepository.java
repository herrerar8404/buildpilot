package com.acdiorr.buildpilot.repository;
import com.acdiorr.buildpilot.entity.HorizontalSurface;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface HorizontalSurfaceRepository extends JpaRepository<HorizontalSurface,Long> {
    List<HorizontalSurface> findByProjectIdOrderById(Long projectId);
    Optional<HorizontalSurface> findByIdAndProjectId(Long id,Long projectId);
}
