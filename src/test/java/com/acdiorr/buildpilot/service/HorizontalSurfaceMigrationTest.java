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
class HorizontalSurfaceMigrationTest {
    @Autowired DataSource dataSource;
    @Test void v19PreservesSharedWallsManualFloorsAndStoredCostsWithoutInventingSurfaces() throws Exception {
        String schema="bp007_"+UUID.randomUUID().toString().replace("-", "");
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("18").load().migrate();
            long wall,other,manual,line;
            try(var connection=dataSource.getConnection()) {
                connection.setSchema(schema);
                try(var sql=connection.createStatement()) {
                    var row=sql.executeQuery("insert into projects(project_name,client_name,status) values ('Before BP007','Test','PENDING') returning id");row.next();long project=row.getLong(1);
                    row=sql.executeQuery("insert into project_levels(project_id,level_index,name,elevation,reference_elevation) values ("+project+",0,'Baja',0,true) returning id");row.next();long level=row.getLong(1);
                    row=sql.executeQuery("insert into rooms(name,project_id,level_id,geometry_mode,wall_count,width,length,height) values ('A',"+project+","+level+",'PHYSICAL_WALLS',1,4,5,2) returning id");row.next();long room=row.getLong(1);
                    row=sql.executeQuery("insert into rooms(name,project_id,level_id,geometry_mode,wall_count,width,length,height) values ('B',"+project+","+level+",'PHYSICAL_WALLS',1,4,5,2) returning id");row.next();other=row.getLong(1);
                    row=sql.executeQuery("insert into physical_walls(room_id,name,side_number,side_offset,length,height,thickness,structural_role,shared_room_id,shared_side_number,shared_offset) values ("+room+",'Compartido',2,0,5,2,0.15,'UNDETERMINED',"+other+",4,0) returning id");row.next();wall=row.getLong(1);
                    row=sql.executeQuery("insert into construction_elements(room_id,physical_wall_id,wall_component,name,element_type,unit_measure,quantity,calculated_area,created_at) values ("+room+","+wall+",'BODY','Muro cuerpo','WALL','M2',10,10,now()) returning id");row.next();long body=row.getLong(1);
                    row=sql.executeQuery("insert into construction_elements(room_id,name,element_type,unit_measure,quantity,created_at) values ("+room+",'Piso manual','FLOOR','M2',20,now()) returning id");row.next();manual=row.getLong(1);
                    row=sql.executeQuery("insert into materials(name,material_type,unit_measure,unit_price,created_at) values ('Before','OTHER','UNIT',10,now()) returning id");row.next();long material=row.getLong(1);
                    row=sql.executeQuery("insert into element_materials(construction_element_id,material_id,required_quantity,performance_per_m2,waste_percentage,final_quantity,calculated_cost,created_at) values ("+body+","+material+",20,2,5,21,210,now()) returning id");row.next();line=row.getLong(1);
                }
            }
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).load().migrate();
            try(var connection=dataSource.getConnection()) {
                connection.setSchema(schema);
                try(var sql=connection.createStatement()) {
                    var row=sql.executeQuery("select w.id,w.shared_room_id,e.horizontal_surface_id,m.id,m.final_quantity,m.calculated_cost from physical_walls w join construction_elements e on e.physical_wall_id=w.id join element_materials m on m.construction_element_id=e.id");
                    assertTrue(row.next());assertEquals(wall,row.getLong(1));assertEquals(other,row.getLong(2));assertNull(row.getObject(3));assertEquals(line,row.getLong(4));assertEquals(0,new BigDecimal("21").compareTo(row.getBigDecimal(5)));assertEquals(0,new BigDecimal("210").compareTo(row.getBigDecimal(6)));
                    row=sql.executeQuery("select quantity,horizontal_surface_id,surface_attachment_id,surface_component from construction_elements where id="+manual);assertTrue(row.next());assertEquals(0,new BigDecimal("20").compareTo(row.getBigDecimal(1)));assertNull(row.getObject(2));assertNull(row.getObject(3));assertNull(row.getObject(4));
                    row=sql.executeQuery("select count(*) from horizontal_surfaces");row.next();assertEquals(0,row.getInt(1));
                }
            }
        } finally {try(var connection=dataSource.getConnection();var sql=connection.createStatement()){sql.execute("drop schema if exists "+schema+" cascade");}}
    }
}
