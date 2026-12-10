package com.acdiorr.buildpilot.service;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.GeometryMode;
import com.acdiorr.buildpilot.exception.PhysicalWallConflictException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import com.acdiorr.buildpilot.stair.StairObstacles;
import org.mockito.junit.jupiter.MockitoExtension;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
@ExtendWith(MockitoExtension.class)
class WallCoincidenceTest {
    @Mock StairObstacles stairs;
    @InjectMocks PhysicalWallService walls;
    BigDecimal d(String v){return new BigDecimal(v);}
    Room room(Long id,String x){var project=Project.builder().id(1L).build();var level=ProjectLevel.builder().id(1L).project(project).build();return Room.builder().id(id).name("Room "+id).project(project).level(level).geometryMode(GeometryMode.PHYSICAL_WALLS).positionX(d(x)).positionY(d("0")).width(d("4")).length(d("5")).height(d("3")).build();}
    PhysicalWall shared(Room a,Room b){return PhysicalWall.builder().id(1L).room(a).name("Compartido").sideNumber(2).offset(d("0")).length(d("2")).height(d("3")).thickness(d(".15")).sharedRoom(b).sharedSideNumber(4).sharedOffset(d("0")).build();}
    @Test void coincidenceAcceptsTheDocumentedDistanceAndRejectsBeyondIt(){
        var a=room(1L,"0");var b=room(2L,"4.0001");var wall=shared(a,b);
        assertDoesNotThrow(()->walls.validateForPlan(a,List.of(wall)));
        b.setPositionX(d("4.0002"));assertThrows(PhysicalWallConflictException.class,()->walls.validateForPlan(a,List.of(wall)));
    }
    @Test void everyEndpointMustFitTheToleranceRatherThanAnAverageDistance(){
        var a=room(1L,"0");var b=room(2L,"4");var wall=shared(a,b);wall.setSharedOffset(d(".0001"));
        assertDoesNotThrow(()->walls.validateForPlan(a,List.of(wall)));
        wall.setSharedOffset(d(".0002"));assertThrows(PhysicalWallConflictException.class,()->walls.validateForPlan(a,List.of(wall)));
    }
}
