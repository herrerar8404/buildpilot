package com.acdiorr.buildpilot.service;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import javax.sql.DataSource;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties="spring.datasource.hikari.schema=public")
class ProjectLevelMigrationTest {
    @Autowired DataSource dataSource;

    @Test void v16AssignsExistingRoomsWithoutInventingDimensionsOrChangingIds() throws Exception {
        String schema = "bp004_" + UUID.randomUUID().toString().replace("-", "");
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
                    .target("15").load().migrate();
            long projectId, roomId;
            try (var connection = dataSource.getConnection()) {
                connection.setSchema(schema);
                try (var statement = connection.createStatement()) {
                    var project = statement.executeQuery("insert into projects(project_name,client_name,status) values ('Legacy','Test','PENDING') returning id");
                    project.next(); projectId = project.getLong(1);
                    var room = statement.executeQuery("insert into rooms(name,project_id,width,length,height) values ('Old room'," + projectId + ",4,5,null) returning id");
                    room.next(); roomId = room.getLong(1);
                }
            }
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).load().migrate();
            try (var connection = dataSource.getConnection()) {
                connection.setSchema(schema);
                try (var statement = connection.createStatement()) {
                    var result = statement.executeQuery("select r.id,r.width,r.length,r.height,l.height,l.elevation,l.reference_elevation,l.level_index from rooms r join project_levels l on l.id=r.level_id and l.project_id=r.project_id where r.id=" + roomId);
                    assertTrue(result.next()); assertEquals(roomId, result.getLong(1));
                    assertEquals(4, result.getBigDecimal(2).intValue()); assertEquals(5, result.getBigDecimal(3).intValue());
                    assertNull(result.getBigDecimal(4)); assertNull(result.getBigDecimal(5));
                    assertEquals(0, result.getBigDecimal(6).intValue()); assertTrue(result.getBoolean(7)); assertEquals(0, result.getInt(8));
                    assertFalse(result.next());
                }
            }
        } finally {
            try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
                statement.execute("drop schema if exists " + schema + " cascade");
            }
        }
    }
}
