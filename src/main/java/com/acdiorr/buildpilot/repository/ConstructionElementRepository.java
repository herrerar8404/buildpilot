package com.acdiorr.buildpilot.repository;

import com.acdiorr.buildpilot.entity.ConstructionElement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ConstructionElementRepository extends JpaRepository<ConstructionElement, Long> {

    @org.springframework.data.jpa.repository.Query(value="select exists(select 1 from work_recipe_applications a where a.element_id=:id or exists(select 1 from jsonb_array_elements(a.snapshot->'report'->'bases') b where (b->>'elementId')::bigint=:id))",nativeQuery=true)
    boolean existsRecipeUse(@org.springframework.data.repository.query.Param("id") Long id);

    List<ConstructionElement> findByHorizontalSurfaceIdOrderById(Long surfaceId);
    List<ConstructionElement> findByRoomId(Long roomId);
    List<ConstructionElement> findByPhysicalWallIdOrderById(Long wallId);
    @org.springframework.data.jpa.repository.Query("select e.room.id from ConstructionElement e where e.id=:id")
    java.util.Optional<Long> findRoomIdById(@org.springframework.data.repository.query.Param("id") Long id);
}

