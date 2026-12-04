-- Existing projects and structural snapshots retain their original location and context.
CREATE TABLE normative_catalog_lock (id INTEGER PRIMARY KEY CHECK(id=1));
INSERT INTO normative_catalog_lock VALUES (1);
CREATE TABLE normative_documents (
 id BIGSERIAL PRIMARY KEY,
 document_key VARCHAR(80) NOT NULL,
 revision_number BIGINT NOT NULL CHECK(revision_number>0),
 metadata_json TEXT NOT NULL,
 retrieval_state VARCHAR(30) NOT NULL CHECK(retrieval_state IN ('REFERENCE_ONLY','STORED','DOWNLOAD_FAILED')),
 content BYTEA,
 media_type VARCHAR(80),
 content_sha256 VARCHAR(64),
 content_size INTEGER NOT NULL DEFAULT 0 CHECK(content_size>=0 AND content_size<=8388608),
 resolved_url TEXT,
 retrieval_error VARCHAR(1000),
 actor VARCHAR(160) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL,
 UNIQUE(document_key,revision_number),
 CHECK((content IS NULL AND content_size=0 AND retrieval_state<>'STORED') OR
       (content IS NOT NULL AND octet_length(content)=content_size AND content_size>0 AND content_sha256 IS NOT NULL AND retrieval_state='STORED'))
);
CREATE TABLE normative_profiles (
 id BIGSERIAL PRIMARY KEY,
 profile_key VARCHAR(80) NOT NULL,
 revision_number BIGINT NOT NULL CHECK(revision_number>0),
 metadata_json TEXT NOT NULL,
 snapshot_hash VARCHAR(64) NOT NULL,
 actor VARCHAR(160) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL,
 UNIQUE(profile_key,revision_number)
);
CREATE TABLE normative_profile_documents (
 profile_id BIGINT NOT NULL REFERENCES normative_profiles(id),
 document_id BIGINT NOT NULL REFERENCES normative_documents(id),
 PRIMARY KEY(profile_id,document_id)
);
CREATE TABLE normative_audit (
 id BIGSERIAL PRIMARY KEY,
 entity_kind VARCHAR(20) NOT NULL CHECK(entity_kind IN ('DOCUMENT','PROFILE')),
 entity_id BIGINT NOT NULL,
 action VARCHAR(40) NOT NULL,
 from_state VARCHAR(30),
 to_state VARCHAR(30),
 reason VARCHAR(2000) NOT NULL,
 actor VARCHAR(160) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX normative_audit_entity ON normative_audit(entity_kind,entity_id,id DESC);
CREATE TABLE project_normative_versions (
 id BIGSERIAL PRIMARY KEY,
 project_id BIGINT NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
 revision_number BIGINT NOT NULL CHECK(revision_number>0),
 location_json TEXT NOT NULL,
 profile_id BIGINT REFERENCES normative_profiles(id),
 reason VARCHAR(2000) NOT NULL,
 actor VARCHAR(160) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL,
 UNIQUE(project_id,revision_number)
);
CREATE TRIGGER immutable_normative_document BEFORE UPDATE OR DELETE ON normative_documents
 FOR EACH ROW EXECUTE FUNCTION prevent_structural_revision_update();
CREATE TRIGGER immutable_normative_profile BEFORE UPDATE OR DELETE ON normative_profiles
 FOR EACH ROW EXECUTE FUNCTION prevent_structural_revision_update();
CREATE TRIGGER immutable_normative_profile_document BEFORE UPDATE OR DELETE ON normative_profile_documents
 FOR EACH ROW EXECUTE FUNCTION prevent_structural_revision_update();
CREATE TRIGGER immutable_normative_audit BEFORE UPDATE OR DELETE ON normative_audit
 FOR EACH ROW EXECUTE FUNCTION prevent_structural_revision_update();
CREATE TRIGGER immutable_project_normative_version BEFORE UPDATE ON project_normative_versions
 FOR EACH ROW EXECUTE FUNCTION prevent_structural_revision_update();
