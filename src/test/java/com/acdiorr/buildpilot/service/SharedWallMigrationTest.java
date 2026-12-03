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
class SharedWallMigrationTest {
    @Autowired DataSource dataSource;
    @Test void v18LeavesExistingPhysicalWallsOpeningsAndCostsUnsharedAndUnchanged() throws Exception {
        String schema="bp006_"+UUID.randomUUID().toString().replace("-", "");
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("17").load().migrate();
            long wallId,openingId,elementId,lineId;
            try(var connection=dataSource.getConnection()) {
                connection.setSchema(schema);
                try(var sql=connection.createStatement()) {
                    var row=sql.executeQuery("insert into projects(project_name,client_name,status) values ('Before BP006','Test','PENDING') returning id");row.next();long project=row.getLong(1);
                    row=sql.executeQuery("insert into project_levels(project_id,level_index,name,elevation,reference_elevation) values ("+project+",0,'Baja',0,true) returning id");row.next();long level=row.getLong(1);
                    row=sql.executeQuery("insert into rooms(name,project_id,level_id,geometry_mode,wall_count,width,length,height) values ('A',"+project+","+level+",'PHYSICAL_WALLS',1,4,5,2) returning id");row.next();long room=row.getLong(1);
                    row=sql.executeQuery("insert into physical_walls(room_id,name,side_number,side_offset,length,height,thickness,structural_role) values ("+room+",'Muro',2,0,5,2,0.15,'UNDETERMINED') returning id");row.next();wallId=row.getLong(1);
                    row=sql.executeQuery("insert into wall_openings(wall_id,opening_type,position_x,position_y,width,height) values ("+wallId+",'WINDOW',1,0,1,1) returning id");row.next();openingId=row.getLong(1);
                    row=sql.executeQuery("insert into construction_elements(room_id,physical_wall_id,wall_component,name,element_type,unit_measure,quantity,calculated_area,created_at) values ("+room+","+wallId+",'BODY','Muro cuerpo','WALL','M2',9,9,now()) returning id");row.next();elementId=row.getLong(1);
                    row=sql.executeQuery("insert into materials(name,material_type,unit_measure,unit_price,created_at) values ('Before','OTHER','UNIT',10,now()) returning id");row.next();long material=row.getLong(1);
                    row=sql.executeQuery("insert into element_materials(construction_element_id,material_id,required_quantity,performance_per_m2,waste_percentage,final_quantity,calculated_cost,created_at) values ("+elementId+","+material+",18,2,5,18.9,189,now()) returning id");row.next();lineId=row.getLong(1);
                }
            }
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).load().migrate();
            try(var connection=dataSource.getConnection()) {
                connection.setSchema(schema);
                try(var sql=connection.createStatement()) {
                    var row=sql.executeQuery("select w.id,w.shared_room_id,w.shared_side_number,w.shared_offset,o.id,e.id,m.id,m.final_quantity,m.calculated_cost from physical_walls w join wall_openings o on o.wall_id=w.id join construction_elements e on e.physical_wall_id=w.id join element_materials m on m.construction_element_id=e.id");
                    assertTrue(row.next());assertEquals(wallId,row.getLong(1));assertNull(row.getObject(2));assertNull(row.getObject(3));assertNull(row.getObject(4));
                    assertEquals(openingId,row.getLong(5));assertEquals(elementId,row.getLong(6));assertEquals(lineId,row.getLong(7));
                    assertEquals(0,new BigDecimal("18.9").compareTo(row.getBigDecimal(8)));assertEquals(0,new BigDecimal("189").compareTo(row.getBigDecimal(9)));assertFalse(row.next());
                }
            }
        } finally { try(var connection=dataSource.getConnection();var sql=connection.createStatement()) {sql.execute("drop schema if exists "+schema+" cascade");} }
    }
}
