ALTER TABLE element_materials ADD COLUMN quantity_mode VARCHAR(10);
ALTER TABLE element_materials ADD COLUMN quantity_provenance VARCHAR(500);
ALTER TABLE element_materials ADD COLUMN unit_price_override NUMERIC(12,2) CHECK(unit_price_override>=0);
UPDATE element_materials em SET quantity_mode=CASE WHEN performance_per_m2 IS NOT NULL AND EXISTS(
 SELECT 1 FROM construction_elements e WHERE e.id=em.construction_element_id AND
 (e.generation_key IS NOT NULL OR e.physical_wall_id IS NOT NULL OR e.horizontal_surface_id IS NOT NULL)) THEN 'AUTO' ELSE 'MANUAL' END,
 quantity_provenance='Estimación anterior a BP-020; origen conservado';
ALTER TABLE element_materials ALTER COLUMN quantity_mode SET NOT NULL;
ALTER TABLE element_materials ALTER COLUMN quantity_mode SET DEFAULT 'AUTO';
ALTER TABLE element_materials ADD CONSTRAINT material_quantity_mode CHECK(quantity_mode IN ('AUTO','MANUAL'));
