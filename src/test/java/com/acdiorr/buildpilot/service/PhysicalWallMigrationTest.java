package com.acdiorr.buildpilot.service;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import javax.sql.DataSource;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties="spring.datasource.hikari.schema=public")
class PhysicalWallMigrationTest {
    @Autowired DataSource dataSource;
    @Test void v17PreservesHistoricalElementsMaterialLinesAndUnknownHeights() throws Exception {
        String schema = "bp005_" + UUID.randomUUID().toString().replace("-", "");
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).target("16").load().migrate();
            long roomId, elementId, lineId;
            try (var connection = dataSource.getConnection()) {
                connection.setSchema(schema);
                try (var statement = connection.createStatement()) {
                    var project = statement.executeQuery("insert into projects(project_name,client_name,status) values ('Legacy','Test','PENDING') returning id"); project.next(); long projectId = project.getLong(1);
                    var level = statement.executeQuery("insert into project_levels(project_id,level_index,name,elevation,reference_elevation) values ("+projectId+",0,'Planta baja',0,true) returning id"); level.next(); long levelId = level.getLong(1);
                    var room = statement.executeQuery("insert into rooms(name,project_id,level_id,width,length,height) values ('Legacy',"+projectId+","+levelId+",4,5,null) returning id"); room.next(); roomId = room.getLong(1);
                    var element = statement.executeQuery("insert into construction_elements(name,element_type,quantity,unit_measure,calculated_area,room_id,created_at,generation_key) values ('Old surface','WALL',12,'M2',12,"+roomId+",now(),'WALL_1') returning id"); element.next(); elementId = element.getLong(1);
                    var material = statement.executeQuery("insert into materials(name,material_type,unit_measure,unit_price,created_at) values ('Legacy material','OTHER','UNIT',10,now()) returning id"); material.next(); long materialId = material.getLong(1);
                    var line = statement.executeQuery("insert into element_materials(construction_element_id,material_id,required_quantity,performance_per_m2,waste_percentage,final_quantity,calculated_cost,created_at) values ("+elementId+","+materialId+",24,2,5,25.2,252,now()) returning id"); line.next(); lineId = line.getLong(1);
                }
            }
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).load().migrate();
            try (var connection = dataSource.getConnection()) {
                connection.setSchema(schema);
                try (var statement = connection.createStatement()) {
                    var result = statement.executeQuery("select r.height,r.geometry_mode,r.wall_count,e.id,e.generation_key,e.physical_wall_id,m.id,m.final_quantity,m.calculated_cost from rooms r join construction_elements e on e.room_id=r.id join element_materials m on m.construction_element_id=e.id where r.id="+roomId);
                    assertTrue(result.next()); assertNull(result.getBigDecimal(1)); assertEquals("LEGACY",result.getString(2)); assertEquals(4,result.getInt(3));
                    assertEquals(elementId,result.getLong(4)); assertEquals("WALL_1",result.getString(5)); assertNull(result.getObject(6));
                    assertEquals(lineId,result.getLong(7)); assertEquals(0,result.getBigDecimal(8).compareTo(new java.math.BigDecimal("25.2")));
                    assertEquals(0,result.getBigDecimal(9).compareTo(new java.math.BigDecimal("252"))); assertFalse(result.next());
                    var walls = statement.executeQuery("select count(*) from physical_walls"); walls.next(); assertEquals(0,walls.getInt(1));
                }
            }
        } finally {
            try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
                statement.execute("drop schema if exists " + schema + " cascade");
            }
        }
    }
}
