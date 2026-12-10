package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.dto.PlanValidationDto.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.exception.*;
import com.acdiorr.buildpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Polygon;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

/** Read-only diagnostics share the geometry rules used by writes. No repairs or reestimation. */
@Service @RequiredArgsConstructor
public class PlanValidationService {
    private final ProjectRepository projects;
    private final RoomRepository rooms;
    private final ProjectLevelRepository levels;
    private final PhysicalWallRepository walls;
    private final HorizontalSurfaceRepository surfaces;
    private final PhysicalWallService physicalWalls;
    private final HorizontalSurfaceService horizontalSurfaces;
    private final StructuralChangeTracker structuralChanges;
    private final com.acdiorr.buildpilot.sidewalk.SidewalkFootprints sidewalks;

    @Transactional(readOnly=true)
    public PlanValidationDto inspect(Long projectId) {
        Project project=projects.findById(projectId).orElseThrow(() -> new ProjectNotFoundException(projectId));
        var allRooms=rooms.findByProjectId(projectId);
        var issues=geometry(project,allRooms,null);
        if(allRooms.isEmpty()) issues.add(issue("NO_SPACES",Severity.PENDING,"Agrega espacios para comprobar la distribución del plano.",null,List.of(),List.of(),List.of()));
        var allLevels=levels.findByProjectIdOrderByLevelIndexAsc(projectId);
        for(ProjectLevel level:allLevels) {
            if(level.getElevation()==null) issues.add(issue("LEVEL_ELEVATION_UNKNOWN",Severity.PENDING,"Completa la elevación de "+level.getName()+" (#"+level.getId()+").",level.getId(),List.of(),List.of(),List.of()));
            for(ProjectLevel other:allLevels) if(level.getLevelIndex()>other.getLevelIndex() && level.getElevation()!=null && other.getElevation()!=null && level.getElevation().compareTo(other.getElevation())<=0)
                issues.add(issue("LEVEL_ORDER",Severity.ERROR,"La elevación de "+level.getName()+" debe ser mayor que la de "+other.getName()+".",level.getId(),List.of(),List.of(),List.of()));
        }
        for(Room room:allRooms) {
            var related=walls.findByRoomIdOrderById(room.getId());
            if(related.isEmpty()) continue;
            try {physicalWalls.validateForPlan(room,related);}
            catch(InvalidTemplateApplicationException | PhysicalWallConflictException | org.springframework.web.server.ResponseStatusException ex) {
                issues.add(issue("WALL_GEOMETRY",Severity.ERROR,"Muros "+related.stream().map(w -> "#"+w.getId()).toList()+" de "+name(room)+": "+ex.getMessage(),levelId(room),ids(room),related.stream().map(PhysicalWall::getId).toList(),List.of()));
            }
        }
        var allSurfaces=surfaces.findByProjectIdOrderById(projectId);
        for(HorizontalSurface surface:allSurfaces) {
            try {horizontalSurfaces.validateForPlan(surface,allSurfaces);}
            catch(HorizontalSurfaceConflictException | InvalidTemplateApplicationException | org.springframework.web.server.ResponseStatusException ex) {
                issues.add(issue("SURFACE_GEOMETRY",Severity.ERROR,"Superficie «"+surface.getName()+"» (#"+surface.getId()+"): "+ex.getMessage(),null,surface.getAttachments().stream().map(a -> a.getRoom().getId()).distinct().toList(),List.of(),List.of(surface.getId())));
            }
        }
        disconnected(allRooms,issues);
        return report(issues);
    }

    /** Caller holds the project lock. Only the edited room's geometric conflicts block its write. */
    public void requireRoom(Room room) {
        var all=new ArrayList<>(rooms.findByProjectId(room.getProject().getId()));
        all.removeIf(other -> room.getId()!=null && room.getId().equals(other.getId()));all.add(room);
        reject(geometry(room.getProject(),all,room));
    }

    /** Used when land dimensions change: all known footprints must fit the new bounds. */
    public void requireLand(Project project) {
        reject(geometry(project,rooms.findByProjectId(project.getId()),null).stream()
                .filter(i -> Set.of("LAND_DIMENSIONS","OUTSIDE_LAND","BOUNDARY_OUTSIDE_LAND","SIDEWALK_OUTSIDE_LAND").contains(i.code())).toList());
    }

    @Transactional
    public PlanValidationDto updateBoundary(Long projectId,BuildableBoundaryRequest request) {
        Project project=projects.findLockedById(projectId).orElseThrow(() -> new ProjectNotFoundException(projectId));
        var points=request.contour().isEmpty()?List.<PlanVertex>of():PlanGeometry.canonical(request.contour());
        project.getBuildableContour().clear();project.getBuildableContour().addAll(points);
        structuralChanges.changed(project);
        reject(geometry(project,rooms.findByProjectId(projectId),null).stream()
                .filter(i -> Set.of("BUILDABLE_CONTOUR","OUTSIDE_BUILDABLE","BOUNDARY_OUTSIDE_LAND").contains(i.code())).toList());
        projects.flush();return inspect(projectId);
    }

    private List<Issue> geometry(Project project,List<Room> all,Room focus) {
        List<Issue> result=new ArrayList<>();Polygon land=null,boundary=null;
        boolean invalidLand=(project.getLandWidth()!=null && project.getLandWidth().signum()<=0) || (project.getLandLength()!=null && project.getLandLength().signum()<=0);
        if(invalidLand) result.add(issue("LAND_DIMENSIONS",Severity.ERROR,"Las dimensiones conocidas del terreno deben ser positivas.",null,List.of(),List.of(),List.of()));
        else if(project.getLandWidth()==null || project.getLandLength()==null)
            result.add(issue("LAND_UNKNOWN",Severity.PENDING,"Completa ancho y largo del terreno: sus límites aún no pueden comprobarse.",null,List.of(),List.of(),List.of()));
        else land=PlanGeometry.shape(new SurfaceRect(BigDecimal.ZERO,BigDecimal.ZERO,project.getLandWidth(),project.getLandLength()),List.of());
        if(!project.getBuildableContour().isEmpty()) {
            try {boundary=PlanGeometry.polygon(project.getBuildableContour());}
            catch(InvalidTemplateApplicationException ex) {result.add(issue("BUILDABLE_CONTOUR",Severity.ERROR,"Límite edificable: "+ex.getMessage(),null,List.of(),List.of(),List.of()));}
            if(land!=null && boundary!=null && !land.covers(boundary)) result.add(issue("BOUNDARY_OUTSIDE_LAND",Severity.ERROR,"El límite edificable excede el terreno definido.",null,List.of(),List.of(),List.of()));
        }
        var exterior = sidewalks.list(project.getId());
        Map<Room,Polygon> known=new LinkedHashMap<>();
        for(Room room:all) {
            List<Issue> local=new ArrayList<>();Polygon polygon=footprint(room,local);
            if(focus==null || room==focus) result.addAll(local);
            if(polygon==null)continue;known.put(room,polygon);
            if(focus!=null && room!=focus)continue;
            if(land!=null && !land.covers(polygon)) result.add(roomIssue("OUTSIDE_LAND",Severity.ERROR,name(room)+" excede el terreno definido; corrige su posición o contorno.",room));
            if(boundary!=null && !boundary.covers(polygon)) result.add(roomIssue("OUTSIDE_BUILDABLE",Severity.ERROR,name(room)+" excede el límite edificable explícito; corrige su posición o contorno.",room));
        }
        for (var sidewalk : exterior) {
            if (focus==null && land!=null && !sidewalk.exterior() && !land.covers(sidewalk.polygon()))
                result.add(issue("SIDEWALK_OUTSIDE_LAND",Severity.ERROR,"La banqueta «"+sidewalk.name()+"» excede el predio.",sidewalk.level(),List.of(),List.of(),List.of()));
            known.forEach((room,area) -> {
                if ((focus==null || focus==room) && Objects.equals(levelId(room),sidewalk.level())
                    && com.acdiorr.buildpilot.sidewalk.SidewalkFootprints.overlaps(area,sidewalk.polygon()))
                    result.add(roomIssue("SIDEWALK_OVERLAP",Severity.ERROR,name(room)+" se solapa con la banqueta «"+sidewalk.name()+"».",room));
            });
        }
        var entries=new ArrayList<>(known.entrySet());
        for(int i=0;i<entries.size();i++) for(int j=0;j<i;j++) {
            var a=entries.get(i);var b=entries.get(j);
            if((focus!=null && a.getKey()!=focus && b.getKey()!=focus) || !Objects.equals(levelId(a.getKey()),levelId(b.getKey())))continue;
            // Interior intersection is strict: touching edges/vertices is allowed; no area is buffered away.
            if(a.getValue().relate(b.getValue(),"T********")) result.add(issue("ROOM_OVERLAP",Severity.ERROR,
                    name(a.getKey())+" y "+name(b.getKey())+" tienen interiores solapados en la misma planta. Corrige posición o contorno.",levelId(a.getKey()),ids(a.getKey(),b.getKey()),List.of(),List.of()));
        }
        return result;
    }

    private Polygon footprint(Room room,List<Issue> issues) {
        if(room.getLevel()==null) issues.add(roomIssue("ROOM_LEVEL_UNKNOWN",Severity.PENDING,"Asigna una planta a "+name(room)+".",room));
        if(room.getHeight()==null) issues.add(roomIssue("ROOM_HEIGHT_UNKNOWN",Severity.PENDING,"Completa la altura de "+name(room)+".",room));
        else if(room.getHeight().signum()<=0) issues.add(roomIssue("ROOM_DIMENSIONS",Severity.ERROR,"La altura de "+name(room)+" debe ser positiva.",room));
        if((room.getWidth()!=null && room.getWidth().signum()<=0) || (room.getLength()!=null && room.getLength().signum()<=0)) {
            issues.add(roomIssue("ROOM_DIMENSIONS",Severity.ERROR,"Las medidas de "+name(room)+" deben ser positivas.",room));return null;
        }
        if(room.getWidth()==null || room.getLength()==null || room.getPositionX()==null || room.getPositionY()==null) {
            issues.add(roomIssue("ROOM_POSITION_UNKNOWN",Severity.PENDING,"Completa medidas y posición de "+name(room)+" para comprobar su contorno.",room));return null;
        }
        if(room.getPositionX().signum()<0 || room.getPositionY().signum()<0) {
            issues.add(roomIssue("ROOM_POSITION",Severity.ERROR,"La posición de "+name(room)+" debe ser no negativa.",room));return null;
        }
        if(room.getGeometryMode()==GeometryMode.LEGACY && room.getShapeType()!=RoomShapeType.RECTANGLE) {
            issues.add(roomIssue("LEGACY_CONTOUR_UNKNOWN",Severity.PENDING,name(room)+" conserva una forma anterior sin contorno medido; no se usa su caja como área real.",room));return null;
        }
        try {
            if(room.getShapeType()==RoomShapeType.IRREGULAR) {
                var normalized=PlanGeometry.canonical(room.getContour());var bounds=PlanGeometry.bounds(normalized);
                if(bounds.getX().signum()!=0 || bounds.getY().signum()!=0 || bounds.getWidth().compareTo(room.getWidth())!=0 || bounds.getLength().compareTo(room.getLength())!=0)
                    throw new InvalidTemplateApplicationException("El contorno local y sus medidas deben coincidir.");
            } else if(room.getShapeType()!=RoomShapeType.RECTANGLE) throw new InvalidTemplateApplicationException("Define un contorno físico explícito.");
            return PlanGeometry.polygon(PlanGeometry.global(room));
        } catch(InvalidTemplateApplicationException ex) {issues.add(roomIssue("ROOM_CONTOUR",Severity.ERROR,name(room)+": "+ex.getMessage(),room));return null;}
    }

    private void disconnected(List<Room> all,List<Issue> issues) {
        Map<Long,List<Room>> byLevel=new LinkedHashMap<>();
        for(Room room:all) byLevel.computeIfAbsent(levelId(room),k -> new ArrayList<>()).add(room);
        for(var entry:byLevel.entrySet()) {
            Map<Room,Polygon> known=new LinkedHashMap<>();
            for(Room room:entry.getValue()){var shape=footprint(room,new ArrayList<>());if(shape!=null)known.put(room,shape);}
            if(known.size()!=entry.getValue().size() || known.size()<2)continue;
            Set<Room> remaining=new LinkedHashSet<>(known.keySet());int groups=0;
            while(!remaining.isEmpty()) {
                groups++;Room start=remaining.iterator().next();remaining.remove(start);Deque<Room> queue=new ArrayDeque<>();queue.add(start);
                while(!queue.isEmpty()) {
                    Room current=queue.removeFirst();
                    for(Room next:List.copyOf(remaining)) if(PlanGeometry.withinTolerance(known.get(current).distance(known.get(next)))){remaining.remove(next);queue.add(next);}
                }
            }
            if(groups>1) issues.add(issue("DISCONNECTED_SPACES",Severity.WARNING,"Hay "+groups+" grupos de espacios desconectados en esta planta: "+entry.getValue().stream().map(PlanValidationService::name).toList()+". Revisa si es intencional; no comprueba puertas ni circulación.",entry.getKey(),entry.getValue().stream().map(Room::getId).toList(),List.of(),List.of()));
        }
    }
    private static String name(Room room){return "Espacio «"+room.getName()+"»"+(room.getId()==null?" (nuevo)":" (#"+room.getId()+")");}
    private static Long levelId(Room room){return room.getLevel()==null?null:room.getLevel().getId();}
    private static List<Long> ids(Room... rooms){return Arrays.stream(rooms).map(Room::getId).filter(Objects::nonNull).distinct().toList();}
    private static Issue roomIssue(String code,Severity severity,String message,Room room){return issue(code,severity,message,levelId(room),ids(room),List.of(),List.of());}
    private static Issue issue(String code,Severity severity,String message,Long level,List<Long> rooms,List<Long> walls,List<Long> surfaces){return new Issue(code,severity,message,level,rooms,walls,surfaces);}
    private static PlanValidationDto report(List<Issue> issues){return new PlanValidationDto(issues.stream().anyMatch(i -> i.severity()==Severity.ERROR)?Status.INVALID:issues.stream().anyMatch(i -> i.severity()==Severity.PENDING)?Status.INCOMPLETE:Status.VALID,"m",new BigDecimal("0.0001"),Instant.now(),List.copyOf(issues));}
    private static void reject(List<Issue> issues){if(issues.stream().anyMatch(i -> i.severity()==Severity.ERROR))throw new PlanValidationException(report(issues));}
}
