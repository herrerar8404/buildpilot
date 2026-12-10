package com.acdiorr.buildpilot.service;

import com.acdiorr.buildpilot.dto.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.entity.enums.*;
import com.acdiorr.buildpilot.exception.*;
import com.acdiorr.buildpilot.mapper.ConstructionElementMapper;
import com.acdiorr.buildpilot.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.*;
import java.util.*;

@Service @RequiredArgsConstructor
public class HorizontalSurfaceService {
    private final ProjectRepository projects;
    private final RoomRepository rooms;
    private final HorizontalSurfaceRepository surfaces;
    private final ConstructionElementRepository elements;
    private final ElementMaterialRepository materials;
    private final ElementMaterialService materialService;
    private final ConstructionElementMapper mapper;
    private final QuotationService quotations;
    private final StructuralChangeTracker structuralChanges;
    private final com.acdiorr.buildpilot.trim.TrimSupportGuard trimSupports;
    private final com.acdiorr.buildpilot.sidewalk.SidewalkFootprints sidewalks;
    private final com.acdiorr.buildpilot.stair.StairObstacles stairs;

    private void lock(Long projectId) { projects.findLockedById(projectId).orElseThrow(() -> new ProjectNotFoundException(projectId)); }
    private HorizontalSurface find(Long projectId,Long id) {
        return surfaces.findByIdAndProjectId(id,projectId).orElseThrow(() -> new HorizontalSurfaceNotFoundException(id));
    }
    @Transactional(readOnly=true)
    public List<HorizontalSurfaceResponseDto> list(Long projectId) {
        if(!projects.existsById(projectId)) throw new ProjectNotFoundException(projectId);
        return surfaces.findByProjectIdOrderById(projectId).stream().map(this::response).toList();
    }
    @Transactional(readOnly=true)
    public HorizontalSurfaceResponseDto get(Long projectId,Long id) { return response(find(projectId,id)); }
    @Transactional
    public HorizontalSurfaceResponseDto create(Long projectId,HorizontalSurfaceRequestDto request) {
        lock(projectId); structuralChanges.changed(projectId);
        if(request.holes().stream().anyMatch(h -> h.id()!=null) || request.attachments().stream().anyMatch(a -> a.id()!=null))
            throw conflict("Los huecos y relaciones nuevos no deben usar IDs existentes.");
        HorizontalSurface surface=HorizontalSurface.builder().project(projects.getReferenceById(projectId)).build();
        apply(surface,request,false);
        validate(surface,surfaces.findByProjectIdOrderById(projectId));
        surfaces.saveAndFlush(surface); synchronize(surface,false); surfaces.flush();
        return response(surface);
    }
    @Transactional
    public HorizontalSurfaceResponseDto update(Long projectId,Long id,HorizontalSurfaceRequestDto request,boolean deleteMaterials) {
        lock(projectId); structuralChanges.changed(projectId); HorizontalSurface surface=find(projectId,id);
        trimSupports.surface(id);
        apply(surface,request,deleteMaterials);
        validate(surface,surfaces.findByProjectIdOrderById(projectId));
        surfaces.flush(); synchronize(surface,false); surfaces.flush();
        return response(surface);
    }
    @Transactional
    public void delete(Long projectId,Long id,boolean deleteMaterials) {
        lock(projectId); structuralChanges.changed(projectId); remove(find(projectId,id),deleteMaterials); quotations.recalculateProjectQuotationIfExists(projectId);
    }
    @Transactional
    public void unlink(Long projectId,Long id,Long attachmentId,boolean deleteMaterials) {
        lock(projectId); structuralChanges.changed(projectId); HorizontalSurface surface=find(projectId,id);
        trimSupports.surface(id);
        SurfaceAttachment attachment=surface.getAttachments().stream().filter(a -> a.getId().equals(attachmentId)).findFirst()
                .orElseThrow(() -> conflict("La relación no pertenece a esta superficie."));
        if(surface.getAttachments().size()==1) remove(surface,deleteMaterials);
        else { removeAttachments(surface,List.of(attachment),deleteMaterials); chooseOwner(surface); surfaces.flush(); synchronize(surface,false); }
        quotations.recalculateProjectQuotationIfExists(projectId);
    }
    @Transactional
    public HorizontalSurfaceResponseDto reestimate(Long projectId,Long id) {
        lock(projectId); HorizontalSurface surface=find(projectId,id);
        validate(surface,surfaces.findByProjectIdOrderById(projectId)); synchronize(surface,true); return response(surface);
    }

    /** Project lock held by room/level service; never silently repair broken geometry/elevations. */
    public void validateProject(Long projectId) {
        var all=surfaces.findByProjectIdOrderById(projectId);
        for(HorizontalSurface surface:all) {
            try { validate(surface,all); }
            catch(HorizontalSurfaceConflictException ex) {throw conflict("Superficie «"+surface.getName()+"» (#"+surface.getId()+"): "+ex.getMessage());}
        }
    }
    /** Remove only the affected finish patches. Surviving memberships keep the common body. */
    public void prepareRoomDeletion(Long projectId,Set<Long> deleting) {
        for(HorizontalSurface surface:surfaces.findByProjectIdOrderById(projectId)) {
            var affected=surface.getAttachments().stream().filter(a -> deleting.contains(a.getRoom().getId())).toList();
            if(affected.isEmpty()) continue;
            if(affected.size()==surface.getAttachments().size()) remove(surface,true);
            else { removeAttachments(surface,affected,true); chooseOwner(surface); surfaces.flush(); synchronize(surface,false); }
        }
    }
    private void chooseOwner(HorizontalSurface surface) {
        boolean stillPresent=surface.getOwnerRoom()!=null && surface.getAttachments().stream().anyMatch(a -> a.getRoom().getId().equals(surface.getOwnerRoom().getId()));
        if(!stillPresent) surface.setOwnerRoom(surface.getAttachments().stream().map(SurfaceAttachment::getRoom)
                .min(Comparator.comparing(Room::getId)).orElseThrow(() -> conflict("La superficie necesita al menos una relación con una habitación.")));
    }
    private void remove(HorizontalSurface surface,boolean confirmed) {
        trimSupports.surface(surface.getId());
        stairs.requireRemoval(surface);
        var current=elements.findByHorizontalSurfaceIdOrderById(surface.getId());
        if(!confirmed && current.stream().anyMatch(e -> (materials.existsByConstructionElementId(e.getId())||elements.existsRecipeUse(e.getId()))))
            throw conflict("La superficie tiene materiales. Confirma deleteMaterials=true para eliminarla con sus acabados.");
        elements.deleteAll(current); elements.flush(); surfaces.delete(surface); surfaces.flush();
    }
    private void removeAttachments(HorizontalSurface surface,List<SurfaceAttachment> removed,boolean confirmed) {
        if(removed.isEmpty()) return;
        Set<Long> ids=removed.stream().map(SurfaceAttachment::getId).collect(java.util.stream.Collectors.toSet());
        var finish=elements.findByHorizontalSurfaceIdOrderById(surface.getId()).stream()
                .filter(e -> e.getSurfaceAttachment()!=null && ids.contains(e.getSurfaceAttachment().getId())).toList();
        if(!confirmed && finish.stream().anyMatch(e -> (materials.existsByConstructionElementId(e.getId())||elements.existsRecipeUse(e.getId()))))
            throw conflict("La relación tiene acabados presupuestados. Confirma deleteMaterials=true para quitarlos.");
        elements.deleteAll(finish); elements.flush(); surface.getAttachments().removeAll(removed);
    }
    private void apply(HorizontalSurface surface,HorizontalSurfaceRequestDto request,boolean confirmed) {
        stairs.requireHoles(surface,request.holes().stream().map(HorizontalSurfaceRequestDto.Hole::id).filter(Objects::nonNull).toList());
        surface.setName(request.name().trim()); surface.setKind(request.kind());
        if(request.contour()!=null) {surface.getContour().clear();surface.getContour().addAll(request.contour().isEmpty()?List.of():PlanGeometry.canonical(request.contour()));}
        surface.setBounds(surface.getContour().isEmpty()?rect(request.x(),request.y(),request.width(),request.length()):PlanGeometry.bounds(surface.getContour()));
        surface.setElevation(request.elevation());surface.setThickness(request.thickness());
        Map<Long,SurfaceHole> oldHoles=new HashMap<>();surface.getHoles().forEach(h -> oldHoles.put(h.getId(),h));
        Set<Long> seen=new HashSet<>();List<SurfaceHole> holes=new ArrayList<>();
        for(var input:request.holes()) {
            SurfaceHole hole=input.id()==null?SurfaceHole.builder().surface(surface).build():oldHoles.get(input.id());
            if(hole==null || (input.id()!=null && !seen.add(input.id()))) throw conflict("ID de hueco ajeno o repetido.");
            hole.setName(input.name().trim());hole.setBounds(rect(input.x(),input.y(),input.width(),input.length()));holes.add(hole);
        }
        surface.getHoles().clear();surface.getHoles().addAll(holes);
        Map<Long,SurfaceAttachment> old=new HashMap<>();surface.getAttachments().forEach(a -> old.put(a.getId(),a));
        seen.clear();List<SurfaceAttachment> replacements=new ArrayList<>();
        for(var input:request.attachments()) {
            SurfaceAttachment attachment=input.id()==null?SurfaceAttachment.builder().surface(surface).build():old.get(input.id());
            if(attachment==null || (input.id()!=null && !seen.add(input.id()))) throw conflict("ID de relación ajeno o repetido.");
            // A materialized finish cannot be reassigned to another room/face by reusing its identity.
            if(input.id()!=null && (!attachment.getRoom().getId().equals(input.roomId()) || attachment.getFace()!=input.face()))
                throw conflict("Para cambiar habitación o cara, quita la relación y crea otra; no se reasignan acabados silenciosamente.");
            attachment.setRoom(rooms.findById(input.roomId()).orElseThrow(() -> new RoomNotFoundException(input.roomId())));
            attachment.setFace(input.face());
            if(input.contour()!=null) {attachment.getContour().clear();attachment.getContour().addAll(input.contour().isEmpty()?List.of():PlanGeometry.canonical(input.contour()));}
            attachment.setBounds(attachment.getContour().isEmpty()?rect(input.x(),input.y(),input.width(),input.length()):PlanGeometry.bounds(attachment.getContour()));replacements.add(attachment);
        }
        if(replacements.isEmpty()) throw conflict("Conserva al menos una relación o elimina explícitamente la superficie.");
        if(surface.getId()!=null) removeAttachments(surface,surface.getAttachments().stream().filter(a -> !replacements.contains(a)).toList(),confirmed);
        surface.getAttachments().clear();surface.getAttachments().addAll(replacements);
        if(surface.getOwnerRoom()==null) surface.setOwnerRoom(replacements.get(0).getRoom());
        chooseOwner(surface);
    }

    private void synchronize(HorizontalSurface surface,boolean reprice) {
        var current=elements.findByHorizontalSurfaceIdOrderById(surface.getId());
        ConstructionElement body=current.stream().filter(e -> e.getSurfaceComponent()==HorizontalSurface.Component.BODY).findFirst()
                .orElseGet(() -> ConstructionElement.builder().horizontalSurface(surface).surfaceComponent(HorizontalSurface.Component.BODY).build());
        ElementType bodyType=switch(surface.getKind()) {case FLOOR -> ElementType.FLOOR;case ROOF -> ElementType.ROOF;case INTERFLOOR -> ElementType.SLAB;};
        synchronizeElement(body,surface.getOwnerRoom(),surface.getName()+" — cuerpo común",bodyType,net(surface.getBounds(),surface.getContour(),surface),reprice);
        for(SurfaceAttachment attachment:surface.getAttachments()) {
            ConstructionElement target=current.stream().filter(e -> e.getSurfaceAttachment()!=null && e.getSurfaceAttachment().getId().equals(attachment.getId())).findFirst()
                    .orElseGet(() -> ConstructionElement.builder().horizontalSurface(surface).surfaceAttachment(attachment).surfaceComponent(attachment.getFace()).build());
            String face=attachment.getFace()==HorizontalSurface.Component.TOP?"piso superior":"plafón inferior";
            synchronizeElement(target,attachment.getRoom(),surface.getName()+" — "+face,attachment.getFace()==HorizontalSurface.Component.TOP?ElementType.FLOOR:ElementType.CEILING,
                    net(attachment.getBounds(),attachment.getContour(),surface),reprice);
        }
        elements.flush(); quotations.recalculateProjectQuotationIfExists(surface.getProject().getId());
    }
    private void synchronizeElement(ConstructionElement target,Room room,String name,ElementType type,BigDecimal area,boolean reprice) {
        boolean changed=target.getCalculatedArea()==null || target.getCalculatedArea().compareTo(area)!=0;
        target.setRoom(room);target.setName(name);target.setElementType(type);target.setUnitMeasure(UnitMeasure.M2);target.setQuantity(area);target.setCalculatedArea(area);elements.save(target);
        if(changed || reprice) for(ElementMaterial line:materials.findByConstructionElementId(target.getId())) if(!line.isManualQuantity())
            materialService.updateElementMaterial(line.getId(),ElementMaterialRequestDto.builder().requiredQuantity(area.multiply(line.getPerformancePerM2()).setScale(4,RoundingMode.HALF_UP))
                    .performancePerM2(line.getPerformancePerM2()).wastePercentage(line.getWastePercentage()).notes(line.getNotes()).build());
    }

    public void validateForPlan(HorizontalSurface surface,List<HorizontalSurface> all) { validate(surface,all); }

    private void validate(HorizontalSurface surface,List<HorizontalSurface> all) {
        for (var sidewalk : sidewalks.list(surface.getProject().getId()))
            if (com.acdiorr.buildpilot.sidewalk.SidewalkFootprints.overlapsSurface(sidewalk,surface))
                throw conflict("La superficie se solapa con la banqueta «"+sidewalk.name()+"».");
        validRect(surface.getBounds()); positive(surface.getThickness());positive(net(surface.getBounds(),surface.getContour(),surface));
        for(int i=0;i<surface.getHoles().size();i++) {
            SurfaceRect hole=surface.getHoles().get(i).getBounds();validRect(hole);
            if(!PlanGeometry.shape(surface.getBounds(),surface.getContour()).covers(PlanGeometry.shape(hole,List.of()))) throw conflict("El hueco debe estar completamente dentro de la superficie.");
            for(int j=0;j<i;j++) if(intersection(hole,surface.getHoles().get(j).getBounds()).signum()>0) throw conflict("Los huecos no pueden solaparse.");
        }
        for(int i=0;i<surface.getAttachments().size();i++) {
            SurfaceAttachment attachment=surface.getAttachments().get(i);Room room=attachment.getRoom();SurfaceRect patch=attachment.getBounds();validRect(patch);
            if(!room.getProject().getId().equals(surface.getProject().getId()) || room.getGeometryMode()!=GeometryMode.PHYSICAL_WALLS || (room.getShapeType()!=RoomShapeType.RECTANGLE && room.getShapeType()!=RoomShapeType.IRREGULAR))
                throw conflict("Vincula una habitación física con contorno explícito del mismo proyecto; no se convierten estimaciones anteriores.");
            if(room.getWidth()==null || room.getLength()==null || room.getPositionX()==null || room.getPositionY()==null || room.getHeight()==null || room.getLevel().getElevation()==null)
                throw conflict("Completa posición, medidas y elevación de planta antes de vincular pisos o cubiertas.");
            if(attachment.getFace()==HorizontalSurface.Component.BODY || (surface.getKind()==HorizontalSurface.Kind.FLOOR && attachment.getFace()!=HorizontalSurface.Component.TOP)
                    || (surface.getKind()==HorizontalSurface.Kind.ROOF && attachment.getFace()!=HorizontalSurface.Component.BOTTOM))
                throw conflict("Selecciona piso superior para un piso, plafón inferior para cubierta o cualquiera de ambas caras para entrepiso.");
            BigDecimal expected=room.getLevel().getElevation().add(attachment.getFace()==HorizontalSurface.Component.BOTTOM?room.getHeight():BigDecimal.ZERO);
            BigDecimal plane=surface.getElevation().subtract(attachment.getFace()==HorizontalSurface.Component.BOTTOM?surface.getThickness():BigDecimal.ZERO);
            if(plane.compareTo(expected)!=0) throw conflict("La cota de la cara no coincide con la habitación: piso = elevación de planta; plafón = elevación + altura. Completa o concilia las cotas.");
            if(!PlanGeometry.shape(surface.getBounds(),surface.getContour()).covers(PlanGeometry.shape(patch,attachment.getContour()))
                    || !PlanGeometry.shape(rect(room.getPositionX(),room.getPositionY(),room.getWidth(),room.getLength()),PlanGeometry.global(room)).covers(PlanGeometry.shape(patch,attachment.getContour())))
                throw conflict("El área de acabado debe caber dentro de la losa y del contorno de su habitación.");
            positive(net(patch,attachment.getContour(),surface));
            for(int j=0;j<i;j++) {var other=surface.getAttachments().get(j);
                if(other.getFace()==attachment.getFace() && PlanGeometry.shape(patch,attachment.getContour()).intersection(PlanGeometry.shape(other.getBounds(),other.getContour())).getArea()>0)
                    throw conflict("Dos acabados de la misma cara no pueden cubrir la misma área; define sus límites sin duplicación.");
            }
            if(elements.findByRoomId(room.getId()).stream().anyMatch(e -> e.getHorizontalSurface()==null && e.getPhysicalWall()==null
                    && EnumSet.of(ElementType.FLOOR,ElementType.CEILING,ElementType.ROOF,ElementType.SLAB).contains(e.getElementType())))
                throw conflict("La habitación conserva pisos/cubiertas manuales. Concilia esos elementos antes de agregar superficies físicas.");
        }
        for(HorizontalSurface other:all) {
            if(Objects.equals(other.getId(),surface.getId())) continue;
            boolean vertical=surface.getElevation().compareTo(other.getElevation().subtract(other.getThickness()))>0
                    && other.getElevation().compareTo(surface.getElevation().subtract(surface.getThickness()))>0;
            if(vertical && PlanGeometry.shape(surface.getBounds(),surface.getContour()).intersection(PlanGeometry.shape(other.getBounds(),other.getContour())).getArea()>0)
                throw conflict("La superficie se solapa con otro cuerpo físico en la misma altura. Vincula la losa existente en lugar de duplicarla.");
        }
        stairs.requireExistingFits(surface);
    }
    private SurfaceRect rect(BigDecimal x,BigDecimal y,BigDecimal width,BigDecimal length) {return new SurfaceRect(x,y,width,length);}
    private void validRect(SurfaceRect r) {positive(r.getWidth());positive(r.getLength());if(r.getX()==null || r.getY()==null || r.getX().signum()<0 || r.getY().signum()<0)throw conflict("Coordenadas no negativas obligatorias.");}
    private BigDecimal intersection(SurfaceRect a,SurfaceRect b) {
        BigDecimal width=a.getX().add(a.getWidth()).min(b.getX().add(b.getWidth())).subtract(a.getX().max(b.getX())).max(BigDecimal.ZERO);
        BigDecimal length=a.getY().add(a.getLength()).min(b.getY().add(b.getLength())).subtract(a.getY().max(b.getY())).max(BigDecimal.ZERO);
        return width.multiply(length);
    }
    private BigDecimal net(SurfaceRect bounds,List<PlanVertex> contour,HorizontalSurface surface) {
        var shape=PlanGeometry.shape(bounds,contour);double area=shape.getArea();
        for(SurfaceHole hole:surface.getHoles())area-=shape.intersection(PlanGeometry.shape(hole.getBounds(),List.of())).getArea();
        return BigDecimal.valueOf(area).setScale(4,RoundingMode.HALF_UP);
    }
    private void positive(BigDecimal value) {
        if(value==null || value.signum()<=0 || value.precision()-value.scale()>10) throw conflict("Medidas y áreas netas positivas dentro de la precisión admitida.");
    }
    private HorizontalSurfaceConflictException conflict(String message) {return new HorizontalSurfaceConflictException(message);}
    private HorizontalSurfaceResponseDto response(HorizontalSurface surface) {
        SurfaceRect b=surface.getBounds();BigDecimal area=net(b,surface.getContour(),surface);
        return new HorizontalSurfaceResponseDto(surface.getId(),surface.getName(),surface.getKind(),b.getX(),b.getY(),b.getWidth(),b.getLength(),surface.getElevation(),surface.getThickness(),
            surface.getOwnerRoom().getId(),surface.getOwnerRoom().getName(),area,area.multiply(surface.getThickness()).setScale(6,RoundingMode.HALF_UP),
            surface.getHoles().stream().map(h -> new HorizontalSurfaceResponseDto.Hole(h.getId(),h.getName(),h.getBounds().getX(),h.getBounds().getY(),h.getBounds().getWidth(),h.getBounds().getLength())).toList(),
            surface.getAttachments().stream().map(a -> new HorizontalSurfaceResponseDto.Attachment(a.getId(),a.getRoom().getId(),a.getRoom().getName(),a.getRoom().getLevel().getId(),a.getFace(),
                a.getBounds().getX(),a.getBounds().getY(),a.getBounds().getWidth(),a.getBounds().getLength(),net(a.getBounds(),a.getContour(),surface),List.copyOf(a.getContour()))).toList(),
            elements.findByHorizontalSurfaceIdOrderById(surface.getId()).stream().map(mapper::toResponseDto).toList(),List.copyOf(surface.getContour()));
    }
}
