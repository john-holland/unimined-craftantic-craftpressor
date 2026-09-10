-- Minecraftuuuum lemma diagnostic flags (treewriter build reads these).
-- Continuuuum analog columns on lemma_bindings are added by UCC LemmaFlagsStore.
CREATE TABLE IF NOT EXISTS lemma_flags (
    lemma_term TEXT PRIMARY KEY,
    tenant TEXT NOT NULL DEFAULT 'minecraftuuuum',
    causes_warnings INTEGER NOT NULL DEFAULT 0,
    causes_errors INTEGER NOT NULL DEFAULT 0,
    updated_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%SZ', 'now'))
);
