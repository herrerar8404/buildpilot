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
    @org.springframework.data.jpa.repository.Query("select e from ConstructionElement e join fetch e.exteriorLevel l where l.project.id=:projectId order by l.id,e.id")
    List<ConstructionElement> findExterior(Long projectId);

    @org.springframework.data.jpa.repository.Query(value="""
        select coalesce(r.project_id,l.project_id) from construction_elements e
        left join rooms r on r.id=e.room_id left join project_levels l on l.id=e.exterior_level_id where e.id=:id
        """,nativeQuery=true)
    java.util.Optional<Long> findProjectIdById(Long id);

    List<ConstructionElement> findByRoomId(Long roomId);
    List<ConstructionElement> findByPhysicalWallIdOrderById(Long wallId);
    @org.springframework.data.jpa.repository.Query("select e.room.id from ConstructionElement e where e.id=:id")
    java.util.Optional<Long> findRoomIdById(@org.springframework.data.repository.query.Param("id") Long id);
}

