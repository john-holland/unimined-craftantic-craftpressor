package com.unimined.craftpressor;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.unimined.craftpressor.compressors.CompressionLoop;
import com.unimined.craftpressor.compressors.RingOrchestrator;
import com.unimined.craftpressor.compressors.VoxelCompressor;
import com.unimined.craftpressor.db.CraftpressorDb;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class CraftpressorMain {
    public static void main(String[] args) throws Exception {
        if (args.length == 0 || "-h".equals(args[0]) || "--help".equals(args[0])) {
            System.out.println("craftpressor init|compress|query|voxel [--db PATH]");
            return;
        }
        Map<String, String> flags = flags(args);
        Path db = Path.of(flags.getOrDefault("db", "minecraftuuuum.db"));
        String cmd = args[0];
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        try (CraftpressorDb store = new CraftpressorDb(db)) {
            switch (cmd) {
                case "init" -> System.out.println("initialized " + store.path());
                case "compress" -> {
                    Path in = Path.of(flags.getOrDefault("in", "."));
                    String type = flags.getOrDefault("type", "voxel");
                    CompressionLoop.Result r = new RingOrchestrator(store).compress(type, in);
                    System.out.println(gson.toJson(CompressionLoop.asMap(r)));
                }
                case "query" -> {
                    String table = flags.getOrDefault("table", "semantic_chunks");
                    System.out.println(gson.toJson(store.queryTable(table, 50)));
                }
                case "voxel" -> {
                    Path in = Path.of(flags.getOrDefault("in", "."));
                    String art = flags.getOrDefault("artwork", VoxelCompressor.artworkIdFrom(in));
                    Integer t = flags.containsKey("t") ? Integer.valueOf(flags.get("t")) : null;
                    String face = flags.getOrDefault("face", "north");
                    new VoxelCompressor(store).compress(in, "image", art, face, t, 16);
                    System.out.println("stored " + art + " face=" + face + " t=" + t);
                }
                default -> {
                    System.err.println("unknown command: " + cmd);
                    System.exit(2);
                }
            }
        }
    }

    static Map<String, String> flags(String[] args) {
        java.util.LinkedHashMap<String, String> out = new java.util.LinkedHashMap<>();
        List<String> rest = new ArrayList<>();
        for (int i = 1; i < args.length; i++) {
            if (args[i].startsWith("--") && i + 1 < args.length) {
                out.put(args[i].substring(2), args[++i]);
            } else {
                rest.add(args[i]);
            }
        }
        return out;
    }
}
