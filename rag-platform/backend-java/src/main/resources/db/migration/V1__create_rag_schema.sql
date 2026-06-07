CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE IF NOT EXISTS mortgage_parent_chunks (
    id BIGSERIAL PRIMARY KEY,
    document_name VARCHAR(255) NOT NULL,
    section_id VARCHAR(50),
    agency VARCHAR(50) NOT NULL,
    guideline_version VARCHAR(100),
    effective_date DATE,
    valid_from DATE,
    valid_to DATE,
    is_current BOOLEAN DEFAULT TRUE,
    document_revision_hash VARCHAR(128),
    source_url TEXT,
    full_text TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS mortgage_child_chunks (
    id BIGSERIAL PRIMARY KEY,
    parent_id BIGINT REFERENCES mortgage_parent_chunks(id) ON DELETE CASCADE,
    child_text TEXT NOT NULL,
    embedding vector(1024),
    agency VARCHAR(50) NOT NULL,
    property_type VARCHAR(50) DEFAULT 'ALL',
    occupancy_type VARCHAR(50) DEFAULT 'ALL',
    loan_program VARCHAR(100) DEFAULT 'ALL',
    overlay_source VARCHAR(255),
    section_id VARCHAR(50),
    guideline_version VARCHAR(100),
    effective_date DATE,
    valid_from DATE,
    valid_to DATE,
    is_current BOOLEAN DEFAULT TRUE,
    table_id VARCHAR(100),
    document_revision_hash VARCHAR(128),
    embedding_model VARCHAR(100),
    embedding_version VARCHAR(100),
    search_text TSVECTOR GENERATED ALWAYS AS (to_tsvector('english', child_text)) STORED
);

CREATE INDEX IF NOT EXISTS idx_child_embedding ON mortgage_child_chunks
USING hnsw (embedding vector_cosine_ops);

CREATE INDEX IF NOT EXISTS idx_child_search_text ON mortgage_child_chunks
USING gin (search_text);

CREATE INDEX IF NOT EXISTS idx_child_metadata ON mortgage_child_chunks (
    agency,
    property_type,
    occupancy_type,
    loan_program,
    section_id,
    is_current
);

CREATE INDEX IF NOT EXISTS idx_child_validity ON mortgage_child_chunks (
    agency,
    valid_from,
    valid_to,
    is_current
);

CREATE TABLE IF NOT EXISTS mortgage_rag_audit_log (
    id BIGSERIAL PRIMARY KEY,
    user_query TEXT NOT NULL,
    requested_as_of_date DATE,
    extracted_metadata JSONB,
    retrieved_child_ids BIGINT[],
    selected_parent_ids BIGINT[],
    response JSONB,
    model_name VARCHAR(100),
    model_version VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);
