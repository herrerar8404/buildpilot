package com.acdiorr.buildpilot.repository;
import com.acdiorr.buildpilot.entity.StructuralRevision;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface StructuralRevisionRepository extends JpaRepository<StructuralRevision,Long> {
 List<StructuralRevision> findByProjectIdOrderByRevisionNumberDesc(Long projectId);
 Optional<StructuralRevision> findByIdAndProjectId(Long id,Long projectId);
 Optional<StructuralRevision> findFirstByProjectIdOrderByRevisionNumberDesc(Long projectId);
}
