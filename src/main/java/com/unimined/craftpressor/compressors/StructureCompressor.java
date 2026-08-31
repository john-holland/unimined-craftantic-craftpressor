package com.unimined.craftpressor.compressors;

import com.unimined.craftpressor.db.CraftpressorDb;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;

public final class StructureCompressor {
    private final CraftpressorDb db;

    public StructureCompressor(CraftpressorDb db) {
        this.db = db;
    }

    public CompressionLoop.Result compress(Path input) throws Exception {
        String bytesHint = Files.exists(input) ? Files.size(input) + "b" : "missing";
        String desc = "structure palette + bounding box from " + input.getFileName() + " (" + bytesHint + ")";
        CompressionLoop.Result r = CompressionLoop.run("world", input.toString(), desc, "simplified-schematic");
        db.insertRun("world", input.toString(), Integer.toHexString(desc.hashCode()), "{\"ring\":\"world\"}");
        Path residual = input.getParent() == null
                ? Path.of("structure-diff.txt")
                : input.getParent().resolve(input.getFileName() + ".diff.txt");
        Files.writeString(residual, r.diff(), StandardCharsets.UTF_8);
        return r;
    }
}
