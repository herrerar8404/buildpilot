package com.acdiorr.buildpilot.repository;
import com.acdiorr.buildpilot.entity.MasonryDossier;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface MasonryDossierRepository extends JpaRepository<MasonryDossier,Long> {
 List<MasonryDossier> findByStructuralRevisionIdOrderByRevisionNumberDesc(Long id);
}
