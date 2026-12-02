package com.acdiorr.buildpilot.repository;
import com.acdiorr.buildpilot.entity.PhysicalWall;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface PhysicalWallRepository extends JpaRepository<PhysicalWall, Long> {
    @org.springframework.data.jpa.repository.Query("select w from PhysicalWall w where w.room.id = :roomId or w.sharedRoom.id = :roomId order by w.id")
    List<PhysicalWall> findByRoomIdOrderById(Long roomId);
    List<PhysicalWall> findByRoomProjectIdOrderById(Long projectId);
    @org.springframework.data.jpa.repository.Query("select w from PhysicalWall w where w.id = :id and (w.room.id = :roomId or w.sharedRoom.id = :roomId)")
    Optional<PhysicalWall> findByIdAndRoomId(Long id, Long roomId);
}
