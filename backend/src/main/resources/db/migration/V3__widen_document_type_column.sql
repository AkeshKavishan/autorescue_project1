-- =====================================================================
-- AutoRescue Flyway migration V3: widen provider_verification_documents.doc_type (M2-DB-02)
-- Defect found by the M2-DB-02 database tests: the column was varchar(20), but its own CHECK
-- allows 'BUSINESS_REGISTRATION', which is 21 characters, so that document type could never be
-- stored. Widened to varchar(30). The allowed values (API docType enum) are unchanged.
-- PostgreSQL only updates the column definition: no data is rewritten.
-- Approved by the owner 2026-12-09. Draft docs/03-database-schema-draft.sql updated to match.
-- NEVER edit this file after it has been applied: corrections are new migrations.
-- =====================================================================

ALTER TABLE provider_verification_documents ALTER COLUMN doc_type TYPE varchar(30);

-- Changing a column's type makes PostgreSQL rewrite the stored text of the CHECK on that column
-- (same meaning, different form). Re-creating the CHECK with its unchanged definition stores it
-- exactly as a fresh database does, so the schema still equals the approved draft line for line.
ALTER TABLE provider_verification_documents
    DROP CONSTRAINT provider_verification_documents_doc_type_check,
    ADD CONSTRAINT provider_verification_documents_doc_type_check
        CHECK (doc_type IN ('BUSINESS_REGISTRATION','NIC','OTHER'));
