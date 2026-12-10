package com.acdiorr.buildpilot.repository;

import com.acdiorr.buildpilot.entity.ElementMaterial;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ElementMaterialRepository extends JpaRepository<ElementMaterial, Long> {

    /**
     * Fetch all ElementMaterial records for a given ConstructionElement,
     * eagerly loading the associated Material to avoid N+1 queries.
     */
    @Query("SELECT em FROM ElementMaterial em " +
           "JOIN FETCH em.material " +
           "WHERE em.constructionElement.id = :constructionElementId")
    List<ElementMaterial> findByConstructionElementId(@Param("constructionElementId") Long constructionElementId);

    @Query("select em from ElementMaterial em join fetch em.material join fetch em.constructionElement ce " +
           "left join ce.room r left join ce.exteriorLevel l where r.project.id = :projectId or l.project.id = :projectId order by em.id")
    List<ElementMaterial> findForQuotation(@Param("projectId") Long projectId);

    @Query("select em.constructionElement.room.id from ElementMaterial em where em.id=:id")
    java.util.Optional<Long> findRoomIdById(@Param("id") Long id);

    @Query(value="""
        select coalesce(r.project_id,l.project_id) from element_materials m join construction_elements e on e.id=m.construction_element_id
        left join rooms r on r.id=e.room_id left join project_levels l on l.id=e.exterior_level_id where m.id=:id
        """,nativeQuery=true)
    java.util.Optional<Long> findProjectIdById(Long id);

    boolean existsByConstructionElementId(Long constructionElementId);

    boolean existsByConstructionElementIdAndMaterialId(Long constructionElementId, Long materialId);

    @Query("SELECT SUM(em.calculatedCost) FROM ElementMaterial em " +
           "JOIN em.constructionElement ce " +
           "LEFT JOIN ce.room r LEFT JOIN ce.exteriorLevel l " +
           "WHERE r.project.id = :projectId OR l.project.id = :projectId")
    java.math.BigDecimal sumCalculatedCostByProjectId(@Param("projectId") Long projectId);
}
