package com.acdiorr.buildpilot.service;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import javax.sql.DataSource;
import java.sql.Connection;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest(properties="spring.datasource.hikari.schema=public")
class PlanValidationMigrationTest {
    @Autowired DataSource dataSource;
    Map<String,String> snapshot(Connection connection) throws Exception {
        Map<String,String> result=new LinkedHashMap<>();
        for(String table:List.of("rooms","room_vertices","physical_walls","construction_elements","element_materials","horizontal_surfaces","surface_attachments","surface_vertices","surface_attachment_vertices")) {
            try(var sql=connection.createStatement();var row=sql.executeQuery("select coalesce(json_agg(row_to_json(t)), '[]'::json)::text from (select * from "+table+" order by 1,2) t")){row.next();result.put(table,row.getString(1));}
        }return result;
    }
    @Test void v21LeavesHistoricOverlapPolygonLinksAndCostsUntouchedWithoutInventingSetbacks() throws Exception {
        String schema="bp009_"+UUID.randomUUID().toString().replace("-", "");
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("20").load().migrate();
            Map<String,String> before;
            try(var c=dataSource.getConnection()) {
                c.setSchema(schema);
                try(var sql=c.createStatement()) {
                    var row=sql.executeQuery("insert into projects(project_name,client_name,status,land_width,land_length) values ('Old','Test','PENDING',20,20) returning id");row.next();long project=row.getLong(1);
                    row=sql.executeQuery("insert into project_levels(project_id,level_index,name,elevation,reference_elevation) values ("+project+",0,'Baja',0,true) returning id");row.next();long level=row.getLong(1);
                    long owner=0;
                    for(int n=0;n<2;n++) {
                        row=sql.executeQuery("insert into rooms(name,project_id,level_id,geometry_mode,shape_type,enclosure,wall_count,width,length,height,position_x,position_y) values ('L "+n+"',"+project+","+level+",'PHYSICAL_WALLS','IRREGULAR','OPEN',0,4,4,3,"+n+",0) returning id");row.next();long room=row.getLong(1);if(n==0)owner=room;
                        int index=0;for(var point:PolygonGeometryTest.l())sql.execute("insert into room_vertices values ("+room+","+(index++)+","+point.getX()+","+point.getY()+")");
                    }
                    row=sql.executeQuery("insert into physical_walls(room_id,name,side_number,side_offset,length,height,thickness,structural_role) values ("+owner+",'Muro',6,0,4,3,0.15,'UNDETERMINED') returning id");row.next();long wall=row.getLong(1);
                    row=sql.executeQuery("insert into horizontal_surfaces(project_id,owner_room_id,name,kind,position_x,position_y,width,length,elevation,thickness) values ("+project+","+owner+",'Piso','FLOOR',0,0,4,4,0,0.1) returning id");row.next();long surface=row.getLong(1);
                    row=sql.executeQuery("insert into surface_attachments(surface_id,room_id,face,position_x,position_y,width,length) values ("+surface+","+owner+",'TOP',0,0,4,4) returning id");row.next();long attachment=row.getLong(1);
                    int index=0;for(var point:PolygonGeometryTest.l()){sql.execute("insert into surface_vertices values ("+surface+","+index+","+point.getX()+","+point.getY()+")");sql.execute("insert into surface_attachment_vertices values ("+attachment+","+(index++)+","+point.getX()+","+point.getY()+")");}
                    row=sql.executeQuery("insert into construction_elements(room_id,physical_wall_id,wall_component,name,element_type,unit_measure,quantity,calculated_area,created_at) values ("+owner+","+wall+",'BODY','Cuerpo','WALL','M2',12,12,now()) returning id");row.next();long element=row.getLong(1);
                    row=sql.executeQuery("insert into materials(name,material_type,unit_measure,unit_price,created_at) values ('Old','OTHER','UNIT',10,now()) returning id");row.next();long material=row.getLong(1);
                    sql.execute("insert into element_materials(construction_element_id,material_id,required_quantity,performance_per_m2,waste_percentage,final_quantity,calculated_cost,created_at) values ("+element+","+material+",12,1,0,12,120,now())");
                }before=snapshot(c);
            }
            // Scope the full-row snapshot to V21: later migrations legitimately add budget metadata columns.
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("21").load().migrate();
            try(var c=dataSource.getConnection()) {
                c.setSchema(schema);assertEquals(before,snapshot(c));
                try(var sql=c.createStatement();var row=sql.executeQuery("select count(*) from project_buildable_vertices")){row.next();assertEquals(0,row.getInt(1));}
            }
        } finally {try(var c=dataSource.getConnection();var sql=c.createStatement()){sql.execute("drop schema if exists "+schema+" cascade");}}
    }
}
