CREATE TABLE IF NOT EXISTS iso_common_points (
    id TEXT PRIMARY KEY,
    artwork_id TEXT NOT NULL,
    point_id TEXT NOT NULL,
    label TEXT,
    kind TEXT NOT NULL,
    views_json TEXT NOT NULL,
    x REAL,
    y REAL,
    z REAL,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now')),
    UNIQUE (artwork_id, point_id)
);
CREATE INDEX IF NOT EXISTS idx_iso_points_art ON iso_common_points(artwork_id);

CREATE TABLE IF NOT EXISTS anim_tree_nodes (
    id TEXT PRIMARY KEY,
    artwork_id TEXT NOT NULL,
    t INTEGER NOT NULL DEFAULT -1,
    node_id TEXT NOT NULL,
    parent_id TEXT,
    quad_path TEXT NOT NULL,
    hull_json TEXT,
    mesh_blob_ref TEXT,
    content_hash TEXT,
    dirty INTEGER NOT NULL DEFAULT 0,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now')),
    UNIQUE (artwork_id, t, node_id)
);
CREATE INDEX IF NOT EXISTS idx_anim_tree_art_t ON anim_tree_nodes(artwork_id, t);

CREATE TABLE IF NOT EXISTS iso_join_specs (
    artwork_id TEXT NOT NULL,
    t INTEGER NOT NULL DEFAULT -1,
    spec_json TEXT NOT NULL,
    created_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now')),
    PRIMARY KEY (artwork_id, t)
);
