CREATE TABLE IF NOT EXISTS mesh_rig_bindings (
    artwork_id TEXT NOT NULL,
    t INTEGER NOT NULL DEFAULT -1,
    bone_name TEXT NOT NULL,
    vertex_indices_json TEXT NOT NULL DEFAULT '[]',
    bounds_json TEXT,
    skin_weights_json TEXT,
    updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now')),
    PRIMARY KEY (artwork_id, t, bone_name)
);
