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
class QuotationHistoryMigrationTest {
 @Autowired DataSource ds;
 @Test void v29KeepsHistoricalCostsAndOnlyCopiesExplicitlyKnownUnitPrices() throws Exception {
  String schema="history_"+UUID.randomUUID().toString().replace("-","");
  try {
   Flyway.configure().dataSource(ds).schemas(schema).defaultSchema(schema).target("28").load().migrate();
   try(var c=ds.getConnection();var s=c.createStatement()) {
    c.setSchema(schema);
    s.execute("insert into projects(id,project_name,client_name,status) values(1,'Anterior','Prueba','PENDING')");
    s.execute("insert into project_levels(id,project_id,level_index,name,elevation,reference_elevation) values(1,1,0,'Baja',0,true)");
    s.execute("insert into rooms(id,name,project_id,level_id,geometry_mode,shape_type,width,length,height) values(1,'Sala',1,1,'LEGACY','RECTANGLE',4,5,3)");
    s.execute("insert into materials(id,name,material_type,unit_measure,unit_price,created_at) values(1,'Material','OTHER','UNIT',999,now())");
    for(int id=1;id<=2;id++) {
     s.execute("insert into construction_elements(id,name,element_type,quantity,unit_measure,room_id,created_at) values("+id+",'Trabajo','OTHER',12,'UNIT',1,now())");
     s.execute("insert into element_materials(id,construction_element_id,material_id,required_quantity,waste_percentage,final_quantity,calculated_cost,quantity_mode,unit_price_override,created_at) values("+id+","+id+",1,12,0,12,"+(id==1?"84,'MANUAL',7":"120,'MANUAL',null")+",now())");
    }
   }
   Flyway.configure().dataSource(ds).schemas(schema).defaultSchema(schema).target("29").load().migrate();
   try(var c=ds.getConnection();var s=c.createStatement()) {
    c.setSchema(schema);
    try(var r=s.executeQuery("select estimated_unit_price,calculated_cost,basis_area from element_materials order by id")){
     assertTrue(r.next());assertEquals(0,r.getBigDecimal(1).compareTo(new BigDecimal("7")));assertEquals(0,r.getBigDecimal(2).compareTo(new BigDecimal("84")));assertNull(r.getBigDecimal(3));
     assertTrue(r.next());assertNull(r.getBigDecimal(1));assertEquals(0,r.getBigDecimal(2).compareTo(new BigDecimal("120")));assertNull(r.getBigDecimal(3));
    }
    try(var r=s.executeQuery("select count(*) from quotation_versions")){r.next();assertEquals(0,r.getInt(1));}
   }
  }finally{try(var c=ds.getConnection();var s=c.createStatement()){s.execute("drop schema if exists "+schema+" cascade");}}
 }
}
