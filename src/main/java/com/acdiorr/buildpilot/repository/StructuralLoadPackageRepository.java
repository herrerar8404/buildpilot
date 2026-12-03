package com.acdiorr.buildpilot.repository;
import com.acdiorr.buildpilot.entity.StructuralLoadPackage;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface StructuralLoadPackageRepository extends JpaRepository<StructuralLoadPackage,Long> {
 List<StructuralLoadPackage> findByStructuralRevisionIdOrderByRevisionNumberDesc(Long id);
}
