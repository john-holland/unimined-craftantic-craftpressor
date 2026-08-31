CREATE TABLE IF NOT EXISTS schema_migrations_note (
    note TEXT
);

CREATE TABLE IF NOT EXISTS semantic_chunks (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    media_type TEXT NOT NULL,
    chunk_key TEXT NOT NULL,
    description_text TEXT,
    diff_blob_ref TEXT,
    parent_id INTEGER,
    quad_path TEXT,
    artwork_id TEXT,
    face TEXT,
    u INTEGER,
    v INTEGER,
    t INTEGER,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now'))
);

CREATE TABLE IF NOT EXISTS unique_kernels (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    chunk_id INTEGER NOT NULL,
    status TEXT NOT NULL DEFAULT 'pending',
    unique_chunk_ref TEXT NOT NULL,
    FOREIGN KEY (chunk_id) REFERENCES semantic_chunks(id)
);

CREATE TABLE IF NOT EXISTS compression_runs (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    media_type TEXT NOT NULL,
    input_ref TEXT,
    output_hash TEXT,
    config_json TEXT,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now'))
);

CREATE TABLE IF NOT EXISTS lemma_bindings (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    lemma_term TEXT NOT NULL,
    address TEXT NOT NULL,
    properties_json TEXT
);

CREATE TABLE IF NOT EXISTS voxel_art (
    artwork_id TEXT PRIMARY KEY,
    source_kind TEXT NOT NULL,
    faces_json TEXT NOT NULL,
    mask_json TEXT,
    brush_json TEXT,
    six_face_complete INTEGER NOT NULL DEFAULT 0,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now'))
);

CREATE TABLE IF NOT EXISTS voxel_addresses (
    address TEXT PRIMARY KEY,
    artwork_id TEXT NOT NULL,
    face TEXT NOT NULL,
    u INTEGER NOT NULL,
    v INTEGER NOT NULL,
    t INTEGER,
    color_hex TEXT,
    brush_id TEXT,
    mask INTEGER NOT NULL DEFAULT 1,
    residual_score REAL,
    FOREIGN KEY (artwork_id) REFERENCES voxel_art(artwork_id)
);

CREATE INDEX IF NOT EXISTS idx_voxel_addresses_art_t ON voxel_addresses(artwork_id, t);
CREATE INDEX IF NOT EXISTS idx_semantic_chunks_key ON semantic_chunks(chunk_key);

CREATE TABLE IF NOT EXISTS artwork_media (
    artwork_id TEXT NOT NULL,
    t INTEGER NOT NULL DEFAULT -1,
    kind TEXT NOT NULL,
    mime TEXT,
    width INTEGER,
    height INTEGER,
    blob BLOB,
    granularity_json TEXT,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now')),
    PRIMARY KEY (artwork_id, t, kind)
);
CREATE INDEX IF NOT EXISTS idx_artwork_media_art ON artwork_media(artwork_id);
