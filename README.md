# unimined-craftantic-craftpressor

USC (unified-semantic-compressor) derivative for Minecraftuuuum. Java + native-friendly CLI: describe → generate proximal → diff → minimize → store.

Ring: `world` → `recipe` → `library` → `data` → `voxel`.

Schema owner for `minecraftuuuum.db`. Sibling of [minecraftuuuum](../minecraftuuuum) and [treewriter](../treewriter) under `prompt-to-minecraft`. Tenant isolation lives in Continuuuum/USC library rows, not this voxel DB.

## CLI

```text
gradlew.bat run --args="init --db ./minecraftuuuum.db"
gradlew.bat run --args="compress --type voxel --in ./sample.png --db ./minecraftuuuum.db"
gradlew.bat run --args="query --table semantic_chunks --db ./minecraftuuuum.db"
gradlew.bat run --args="voxel --in ./frame.png --faces 6 --artwork demo --t 0 --db ./minecraftuuuum.db"
```

## Addresses

`{artworkId}:{face}:{u}:{v}[:t]`

Faces: `up|down|north|south|east|west`. Video frames set `t` to the frame index. Every video frame is a full voxel ingest job.
