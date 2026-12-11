package com.acdiorr.buildpilot.repository;
import com.acdiorr.buildpilot.entity.StructuralLoadPackage;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface StructuralLoadPackageRepository extends JpaRepository<StructuralLoadPackage,Long> {
 Optional<StructuralLoadPackage> findFirstByStructuralRevisionIdOrderByRevisionNumberDesc(Long id);
 List<StructuralLoadPackage> findByStructuralRevisionIdOrderByRevisionNumberDesc(Long id);
}
