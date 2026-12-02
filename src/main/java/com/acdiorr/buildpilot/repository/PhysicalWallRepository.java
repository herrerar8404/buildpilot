package com.acdiorr.buildpilot.repository;
import com.acdiorr.buildpilot.entity.PhysicalWall;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface PhysicalWallRepository extends JpaRepository<PhysicalWall, Long> {
    List<PhysicalWall> findByRoomIdOrderById(Long roomId);
    List<PhysicalWall> findByRoomProjectIdOrderById(Long projectId);
    Optional<PhysicalWall> findByIdAndRoomId(Long id, Long roomId);
}
