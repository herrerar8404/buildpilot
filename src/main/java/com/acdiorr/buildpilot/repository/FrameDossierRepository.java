package com.acdiorr.buildpilot.repository;

import com.acdiorr.buildpilot.entity.FrameDossier;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FrameDossierRepository extends JpaRepository<FrameDossier, Long> {
    Optional<FrameDossier> findFirstByStructuralRevisionIdOrderByRevisionNumberDesc(Long revisionId);
    List<FrameDossier> findByStructuralRevisionIdOrderByRevisionNumberDesc(Long revisionId);
}
