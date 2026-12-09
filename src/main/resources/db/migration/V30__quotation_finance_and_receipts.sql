ALTER TABLE quotations ADD COLUMN commercial_settings JSONB;
CREATE TABLE quotation_payment_events (
  id BIGSERIAL PRIMARY KEY,
  version_id BIGINT NOT NULL REFERENCES quotation_versions(id),
  kind VARCHAR(12) NOT NULL CHECK(kind IN ('ADVANCE','PAYMENT','VOID')),
  payment_date DATE NOT NULL,
  amount NUMERIC(14,2) NOT NULL,
  method VARCHAR(60),
  reference VARCHAR(150),
  reason VARCHAR(500),
  voids_id BIGINT UNIQUE REFERENCES quotation_payment_events(id),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CHECK ((kind IN ('ADVANCE','PAYMENT') AND amount>0 AND method IS NOT NULL AND reference IS NOT NULL AND voids_id IS NULL)
    OR (kind='VOID' AND amount=0 AND reason IS NOT NULL AND voids_id IS NOT NULL))
);
CREATE INDEX quotation_payment_events_version ON quotation_payment_events(version_id,id);
CREATE FUNCTION prevent_quotation_payment_mutation() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Payment events are immutable; append a void event'; END $$;
CREATE TRIGGER immutable_quotation_payment BEFORE UPDATE OR DELETE ON quotation_payment_events
  FOR EACH ROW EXECUTE FUNCTION prevent_quotation_payment_mutation();
