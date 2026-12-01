package com.acdiorr.buildpilot.repository;

import com.acdiorr.buildpilot.entity.Room;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RoomRepository extends JpaRepository<Room, Long> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select r from Room r where r.id = :id")
    java.util.Optional<Room> findLockedById(@org.springframework.data.repository.query.Param("id") Long id);

    List<Room> findByProjectId(Long projectId);

    @org.springframework.data.jpa.repository.Query("select distinct r from Room r left join fetch r.elements where r.project.id = :projectId order by r.id")
    List<Room> findWithElementsByProjectId(@org.springframework.data.repository.query.Param("projectId") Long projectId);

    boolean existsByProjectId(Long projectId);
}

