package com.acdiorr.buildpilot.repository;

import com.acdiorr.buildpilot.entity.PreliminaryLayoutSelection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PreliminaryLayoutSelectionRepository extends JpaRepository<PreliminaryLayoutSelection, Long> {
    List<PreliminaryLayoutSelection> findByStructuralRevisionIdOrderByIdDesc(Long revisionId);
    Optional<PreliminaryLayoutSelection> findByStructuralRevisionIdAndSelectionHash(Long revisionId, String selectionHash);
    Optional<PreliminaryLayoutSelection> findByStructuralRevisionIdAndId(Long revisionId, Long id);
}
