package com.unimined.craftpressor.compressors;

import com.unimined.craftpressor.db.CraftpressorDb;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

public final class RingOrchestrator {
    public static final List<String> RING = List.of("world", "recipe", "library", "data", "voxel");

    private final CraftpressorDb db;

    public RingOrchestrator(CraftpressorDb db) {
        this.db = db;
    }

    public CompressionLoop.Result compress(String type, Path input) throws Exception {
        String t = type == null ? "voxel" : type.toLowerCase(Locale.ROOT);
        return switch (t) {
            case "world", "structure", "schematic" -> new StructureCompressor(db).compress(input);
            case "voxel", "image", "video", "mesh", "voxel_art" -> new VoxelCompressor(db).compress(input, t, null);
            default -> new VoxelCompressor(db).compress(input, t, null);
        };
    }
}
