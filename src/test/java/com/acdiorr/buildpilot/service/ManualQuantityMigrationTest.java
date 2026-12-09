package com.acdiorr.buildpilot.service;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import javax.sql.DataSource;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest(properties="spring.datasource.hikari.schema=public")
class ManualQuantityMigrationTest {
 @Autowired DataSource ds;
 @Test void v28AddsOriginsWithoutRepricingOrConvertingHistoricManualInputs() throws Exception {
  String schema="manual_"+UUID.randomUUID().toString().replace("-","");
  try {
   Flyway.configure().dataSource(ds).schemas(schema).defaultSchema(schema).target("27").load().migrate();
   try(var c=ds.getConnection();var s=c.createStatement()) {
    c.setSchema(schema);
    s.execute("insert into projects(id,project_name,client_name,status) values(1,'Anterior','Prueba','PENDING')");
    s.execute("insert into project_levels(id,project_id,level_index,name,elevation,reference_elevation) values(1,1,0,'Baja',0,true)");
    s.execute("insert into rooms(id,name,project_id,level_id,geometry_mode,shape_type,width,length,height) values(1,'Sala',1,1,'LEGACY','RECTANGLE',4,5,3)");
    s.execute("insert into materials(id,name,material_type,unit_measure,unit_price,created_at) values(1,'Material','OTHER','UNIT',999,now())");
    for(int id=1;id<=2;id++) {
     s.execute("insert into construction_elements(id,name,element_type,quantity,calculated_area,unit_measure,room_id,generation_key,created_at) values("+id+",'Trabajo','OTHER',12,12,'M2',1,"+(id==1?"'WALL_1'":"null")+",now())");
     s.execute("insert into element_materials(id,construction_element_id,material_id,required_quantity,performance_per_m2,waste_percentage,final_quantity,calculated_cost,created_at) values("+id+","+id+",1,12,1,0,12,120,now())");
    }
   }
   Flyway.configure().dataSource(ds).schemas(schema).defaultSchema(schema).target("28").load().migrate();
   try(var c=ds.getConnection();var s=c.createStatement()) {
    c.setSchema(schema);
    try(var r=s.executeQuery("select * from element_materials order by id")) {
     for(String mode:new String[]{"AUTO","MANUAL"}) {
      assertTrue(r.next());assertEquals(mode,r.getString("quantity_mode"));assertNotNull(r.getString("quantity_provenance"));
      assertNull(r.getBigDecimal("unit_price_override"));assertEquals(0,r.getBigDecimal("required_quantity").compareTo(new java.math.BigDecimal("12")));
      assertEquals(0,r.getBigDecimal("calculated_cost").compareTo(new java.math.BigDecimal("120")));
     }
    }
   }
  } finally {try(var c=ds.getConnection();var s=c.createStatement()){s.execute("drop schema if exists "+schema+" cascade");}}
 }
}
