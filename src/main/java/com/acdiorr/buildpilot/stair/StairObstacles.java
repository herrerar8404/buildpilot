package com.acdiorr.buildpilot.stair;

import static com.acdiorr.buildpilot.stair.StairGeometry.*;
import com.acdiorr.buildpilot.entity.*;
import com.acdiorr.buildpilot.service.PlanGeometry;
import java.math.BigDecimal;
import java.util.*;
import org.locationtech.jts.geom.Geometry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public class StairObstacles {
    public record Stored(long id, String name, BigDecimal clearance, List<Long> holeIds, Model model) {}
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public StairObstacles(JdbcTemplate db,ObjectMapper json) { this.db=db; this.json=json; }

    public List<Stored> list(long project) {
        return db.query("""
            SELECT s.id,s.name,s.geometry::text,s.definition->>'clearance',
                   COALESCE((SELECT jsonb_agg(l.hole_id) FROM stair_hole_links l WHERE l.stair_id=s.id),'[]'::jsonb)::text
            FROM staircases s WHERE s.project_id=? ORDER BY s.id
            """, (rs,n)->new Stored(rs.getLong(1),rs.getString(2),
                rs.getString(4)==null?null:new BigDecimal(rs.getString(4)),
                List.of(json.readValue(rs.getString(5),Long[].class)),json.readValue(rs.getString(3),Model.class)),project);
    }

    public void requireLevel(long project,ProjectLevel proposed) {
        var saved=db.query("""
            SELECT name,CASE WHEN from_level_id=? THEN definition->>'fromElevation' ELSE definition->>'toElevation' END
            FROM staircases WHERE project_id=? AND ((from_level_id=? AND definition->>'position'='INTERIOR') OR to_level_id=?)
            """,(rs,n)->Map.entry(rs.getString(1),new BigDecimal(rs.getString(2))),
            proposed.getId(),project,proposed.getId(),proposed.getId());
        for (var entry:saved) if (proposed.getElevation()==null || entry.getValue().subtract(proposed.getElevation()).abs().doubleValue()>EPS)
            throw conflict("La nueva cota desconecta la escalera «"+entry.getKey()+"». Reasigna su llegada o arranque primero.");
    }

    public boolean usesLevel(long project,long level) {
        return Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS (SELECT 1 FROM staircases WHERE project_id=? AND (from_level_id=? OR to_level_id=?))
            """,Boolean.class,project,level,level));
    }

    public void requireRemoval(HorizontalSurface surface) {
        if (Boolean.TRUE.equals(db.queryForObject("""
            SELECT EXISTS (SELECT 1 FROM stair_landing_links WHERE surface_id=? UNION ALL
                SELECT 1 FROM stair_hole_links l JOIN surface_holes h ON h.id=l.hole_id WHERE h.surface_id=?)
            """,Boolean.class,surface.getId(),surface.getId())))
            throw conflict("La superficie contiene un descanso o hueco vinculado a una escalera. Reasigna ese vínculo primero.");
    }

    public void requireHoles(HorizontalSurface surface,Collection<Long> retained) {
        if (surface.getId()==null) return;
        var linked=db.queryForList("""
            SELECT l.hole_id FROM stair_hole_links l JOIN surface_holes h ON h.id=l.hole_id WHERE h.surface_id=?
            """,Long.class,surface.getId());
        if(!retained.containsAll(linked)) throw conflict("Reasigna el hueco vinculado a la escalera antes de eliminarlo.");
    }

    public void requireWall(PhysicalWall wall) {
        for(var stair:list(wall.getRoom().getProject().getId())) checkWall(stair,wall);
    }

    public static void checkWall(Stored stair,PhysicalWall wall) {
        var room=wall.getRoom();
        if(room.getPositionX()==null || room.getPositionY()==null || room.getLevel().getElevation()==null) return;
        var side=PlanGeometry.roomEdge(room,wall.getSideNumber());
        var footprint=new org.locationtech.jts.geom.GeometryFactory().createLineString(new org.locationtech.jts.geom.Coordinate[]{
            side.at(wall.getOffset()),side.at(wall.getOffset().add(wall.getLength()))});
        double bottom=room.getLevel().getElevation().doubleValue(), top=bottom+wall.getHeight().doubleValue();
        double head=stair.clearance()==null?0:stair.clearance().doubleValue();
        for(var run:stair.model().flights()) {
            var overlap=clip(run,bottom,top,head);
            if(overlap!=null && overlap.relate(footprint,"T********"))
                throw conflict("La escalera «"+stair.name()+"» atraviesa el eje del muro «"+wall.getName()+"».");
        }
        for(var pad:stair.model().landings()) if(pad.elevation().doubleValue()<top-EPS
            && pad.elevation().doubleValue()+head>bottom-EPS && polygon(pad.contour()).relate(footprint,"T********"))
            throw conflict("Un descanso de «"+stair.name()+"» atraviesa el eje del muro «"+wall.getName()+"».");
    }

    public void requireExistingFits(HorizontalSurface surface) {
        for (var stair:list(surface.getProject().getId())) {
            checkSurface(stair,surface);
        }
    }

    public static Set<Long> checkSurface(Stored stair,HorizontalSurface surface) {
        var slab=PlanGeometry.shape(surface.getBounds(),surface.getContour());
        double upper=surface.getElevation().doubleValue();
        double lower=upper-surface.getThickness().doubleValue();
        double clearance=stair.clearance()==null?0:stair.clearance().doubleValue();
        var used=new HashSet<Long>();
        for(var run:stair.model().flights()) {
            var contact=clip(run,lower,upper,clearance);
            if (contact!=null) requireOpening(stair,surface,contact.intersection(slab),used);
        }
        for(var pad:stair.model().landings()) {
            var shape=polygon(pad.contour()); double z=pad.elevation().doubleValue();
            if (Objects.equals(pad.sharedSurfaceId(),surface.getId()) && surface.getId()!=null) {
                Geometry clear=slab;
                for(var hole:surface.getHoles()) clear=clear.difference(PlanGeometry.shape(hole.getBounds(),List.of()));
                if (Math.abs(z-upper)>EPS || !clear.covers(shape))
                    throw conflict("El descanso de «"+stair.name()+"» ya no coincide con la losa compartida.");
            } else if (upper>z+EPS && lower<z+clearance+EPS) {
                requireOpening(stair,surface,shape.intersection(slab),used);
            } else if (Math.abs(upper-z)<=EPS && slab.relate(shape,"T********")) {
                throw conflict("El descanso de «"+stair.name()+"» coincide con una losa. Vincúlala para evitar duplicar el componente.");
            }
        }
        return used;
    }

    private static void requireOpening(Stored stair,HorizontalSurface surface,Geometry occupied,Set<Long> used) {
        if (occupied.isEmpty() || occupied.getArea()<=1e-9) return;
        for(var hole:surface.getHoles()) {
            if (hole.getId()!=null && stair.holeIds().contains(hole.getId())
                && PlanGeometry.shape(hole.getBounds(),List.of()).buffer(EPS).covers(occupied)) {
                used.add(hole.getId()); return;
            }
        }
        throw conflict("La escalera «"+stair.name()+"» interfiere con «"+surface.getName()+"». Selecciona un hueco compatible con el tramo y la altura libre indicada.");
    }

    public static Geometry clip(Run run,double bottom,double top,double clearance) {
        double base=run.base().doubleValue(), rise=run.top().doubleValue()-base;
        // The walking envelope may be up to one riser above the interpolated line.
        double first=Math.max(0,(bottom-clearance-rise/run.risers()-base)/rise);
        double last=Math.min(1,(top-base)/rise);
        return last-first>1e-9 ? travelSlice(run,first,last) : null;
    }
}
