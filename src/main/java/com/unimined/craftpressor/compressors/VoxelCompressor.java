package com.unimined.craftpressor.compressors;

import com.unimined.craftpressor.db.CraftpressorDb;
import com.unimined.craftpressor.voxel.SixFaceVoxel;
import com.unimined.craftpressor.voxel.VoxelAddress;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class VoxelCompressor {
    private final CraftpressorDb db;

    public VoxelCompressor(CraftpressorDb db) {
        this.db = db;
    }

    public CompressionLoop.Result compress(Path input, String mediaType, Integer t) throws Exception {
        return compress(input, mediaType, artworkIdFrom(input), "north", t, SixFaceVoxel.DEFAULT_GRID);
    }

    public CompressionLoop.Result compress(
            Path input,
            String mediaType,
            String artworkId,
            String currentFace,
            Integer t,
            int grid)
            throws Exception {
        return compress(input, mediaType, artworkId, currentFace, t, grid, true);
    }

    public CompressionLoop.Result compress(
            Path input,
            String mediaType,
            String artworkId,
            String currentFace,
            Integer t,
            int grid,
            boolean cloneNeighbors)
            throws Exception {
        BufferedImage src = loadOrPlaceholder(input);
        SixFaceVoxel art = new SixFaceVoxel(artworkId, grid, t);
        String face = VoxelAddress.normalizeFace(currentFace);
        art.ingestImage(face, src);
        if (cloneNeighbors) {
            for (String other : VoxelAddress.FACES) {
                if (!other.equals(face)) {
                    art.ingestImage(other, src);
                }
            }
        }
        db.storeVoxelArt(art, mediaType);
        String desc = "voxel six-face grid=" + grid + " face=" + face + " t=" + t + " src=" + input;
        CompressionLoop.Result r = CompressionLoop.run("voxel_art", artworkId, desc, "pixelated-" + grid);
        db.insertRun("voxel_art", input.toString(), artworkId, "{\"faces\":6,\"t\":" + t + "}");
        return r;
    }

    public static String artworkIdFrom(Path input) {
        String name = input.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        return stem.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "-");
    }

    private static BufferedImage loadOrPlaceholder(Path input) throws Exception {
        if (input != null && Files.exists(input)) {
            String n = input.getFileName().toString().toLowerCase(Locale.ROOT);
            if (n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".gif")
                    || n.endsWith(".bmp")) {
                BufferedImage img = ImageIO.read(input.toFile());
                if (img != null) {
                    return img;
                }
            }
        }
        BufferedImage ph = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                ph.setRGB(x, y, ((x + y) % 2 == 0) ? 0xff8b8b8b : 0xff5a5a5a);
            }
        }
        return ph;
    }
}
