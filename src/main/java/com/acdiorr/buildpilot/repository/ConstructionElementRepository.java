package com.acdiorr.buildpilot.repository;

import com.acdiorr.buildpilot.entity.ConstructionElement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ConstructionElementRepository extends JpaRepository<ConstructionElement, Long> {

    List<ConstructionElement> findByHorizontalSurfaceIdOrderById(Long surfaceId);
    List<ConstructionElement> findByRoomId(Long roomId);
    List<ConstructionElement> findByPhysicalWallIdOrderById(Long wallId);
    @org.springframework.data.jpa.repository.Query("select e.room.id from ConstructionElement e where e.id=:id")
    java.util.Optional<Long> findRoomIdById(@org.springframework.data.repository.query.Param("id") Long id);
}

