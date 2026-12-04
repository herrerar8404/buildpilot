package com.acdiorr.buildpilot.service;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import javax.sql.DataSource;
import java.math.BigDecimal;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest(properties="spring.datasource.hikari.schema=public")
class PolygonMigrationTest {
    @Autowired DataSource dataSource;
    @Test void v20PreservesRectanglesLegacyShapesSharedWallsSurfacesAndStoredCosts() throws Exception {
        String schema="bp008_"+UUID.randomUUID().toString().replace("-", "");
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("19").load().migrate();
            long wall,opening,surface,attachment,line;
            try(var connection=dataSource.getConnection()) {
                connection.setSchema(schema);
                try(var sql=connection.createStatement()) {
                    var row=sql.executeQuery("insert into projects(project_name,client_name,status) values ('Before BP008','Test','PENDING') returning id");row.next();long project=row.getLong(1);
                    row=sql.executeQuery("insert into project_levels(project_id,level_index,name,elevation,reference_elevation) values ("+project+",0,'Baja',0,true) returning id");row.next();long level=row.getLong(1);
                    row=sql.executeQuery("insert into rooms(name,project_id,level_id,geometry_mode,wall_count,width,length,height) values ('A',"+project+","+level+",'PHYSICAL_WALLS',1,4,5,3) returning id");row.next();long room=row.getLong(1);
                    row=sql.executeQuery("insert into rooms(name,project_id,level_id,geometry_mode,wall_count,width,length,height) values ('B',"+project+","+level+",'PHYSICAL_WALLS',1,4,5,3) returning id");row.next();long other=row.getLong(1);
                    sql.execute("insert into rooms(name,project_id,level_id,shape_type,geometry_mode,wall_count,width,length,height) values ('Old irregular',"+project+","+level+",'IRREGULAR','LEGACY',3,4,5,3)");
                    row=sql.executeQuery("insert into physical_walls(room_id,name,side_number,side_offset,length,height,thickness,structural_role,shared_room_id,shared_side_number,shared_offset) values ("+room+",'Compartido',2,0.25,4,3,0.15,'UNDETERMINED',"+other+",4,0.25) returning id");row.next();wall=row.getLong(1);
                    row=sql.executeQuery("insert into wall_openings(wall_id,opening_type,position_x,position_y,width,height) values ("+wall+",'WINDOW',0.75,0,1,1) returning id");row.next();opening=row.getLong(1);
                    row=sql.executeQuery("insert into horizontal_surfaces(project_id,owner_room_id,name,kind,position_x,position_y,width,length,elevation,thickness) values ("+project+","+room+",'Piso','FLOOR',0,0,4,5,0,0.1) returning id");row.next();surface=row.getLong(1);
                    row=sql.executeQuery("insert into surface_attachments(surface_id,room_id,face,position_x,position_y,width,length) values ("+surface+","+room+",'TOP',0,0,4,5) returning id");row.next();attachment=row.getLong(1);
                    row=sql.executeQuery("insert into construction_elements(room_id,horizontal_surface_id,surface_attachment_id,surface_component,name,element_type,unit_measure,quantity,calculated_area,created_at) values ("+room+","+surface+","+attachment+",'TOP','Piso acabado','FLOOR','M2',20,20,now()) returning id");row.next();long element=row.getLong(1);
                    row=sql.executeQuery("insert into materials(name,material_type,unit_measure,unit_price,created_at) values ('Before','OTHER','UNIT',10,now()) returning id");row.next();long material=row.getLong(1);
                    row=sql.executeQuery("insert into element_materials(construction_element_id,material_id,required_quantity,performance_per_m2,waste_percentage,final_quantity,calculated_cost,created_at) values ("+element+","+material+",40,2,5,42,420,now()) returning id");row.next();line=row.getLong(1);
                }
            }
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).load().migrate();
            try(var connection=dataSource.getConnection()) {
                connection.setSchema(schema);
                try(var sql=connection.createStatement()) {
                    var row=sql.executeQuery("select id,side_offset,length,shared_offset from physical_walls");assertTrue(row.next());assertEquals(wall,row.getLong(1));assertEquals(0,new BigDecimal(".25").compareTo(row.getBigDecimal(2)));assertEquals(0,new BigDecimal("4").compareTo(row.getBigDecimal(3)));assertEquals(0,new BigDecimal(".25").compareTo(row.getBigDecimal(4)));
                    row=sql.executeQuery("select id,position_x from wall_openings");row.next();assertEquals(opening,row.getLong(1));assertEquals(0,new BigDecimal(".75").compareTo(row.getBigDecimal(2)));
                    row=sql.executeQuery("select s.id,a.id,m.id,m.final_quantity,m.calculated_cost from horizontal_surfaces s join surface_attachments a on a.surface_id=s.id join construction_elements e on e.surface_attachment_id=a.id join element_materials m on m.construction_element_id=e.id");assertTrue(row.next());assertEquals(surface,row.getLong(1));assertEquals(attachment,row.getLong(2));assertEquals(line,row.getLong(3));assertEquals(0,new BigDecimal("42").compareTo(row.getBigDecimal(4)));assertEquals(0,new BigDecimal("420").compareTo(row.getBigDecimal(5)));
                    row=sql.executeQuery("select count(*) from rooms where enclosure='UNSPECIFIED'");row.next();assertEquals(3,row.getInt(1));
                    row=sql.executeQuery("select shape_type,geometry_mode from rooms where name='Old irregular'");row.next();assertEquals("IRREGULAR",row.getString(1));assertEquals("LEGACY",row.getString(2));
                    for(String table:new String[]{"room_vertices","surface_vertices","surface_attachment_vertices"}){row=sql.executeQuery("select count(*) from "+table);row.next();assertEquals(0,row.getInt(1));}
                }
            }
        } finally {try(var connection=dataSource.getConnection();var sql=connection.createStatement()){sql.execute("drop schema if exists "+schema+" cascade");}}
    }
}
