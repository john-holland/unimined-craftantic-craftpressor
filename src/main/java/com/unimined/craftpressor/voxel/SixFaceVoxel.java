package com.unimined.craftpressor.voxel;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Six Minecraft cube faces plus PixelLight grids. Fold 3 defaults: pixelated current face
 * and slim neighbor strips for the other five faces.
 */
public final class SixFaceVoxel {
    public static final int DEFAULT_GRID = 16;

    private final String artworkId;
    private final int grid;
    private final Integer t;
    private final Map<String, int[][]> faces = new LinkedHashMap<>();
    private final Map<String, boolean[][]> masks = new LinkedHashMap<>();
    private final Map<String, String[][]> brushes = new LinkedHashMap<>();

    public SixFaceVoxel(String artworkId, int grid, Integer t) {
        this.artworkId = artworkId;
        this.grid = grid;
        this.t = t;
        for (String face : VoxelAddress.FACES) {
            faces.put(face, new int[grid][grid]);
            masks.put(face, new boolean[grid][grid]);
            brushes.put(face, new String[grid][grid]);
        }
    }

    public String artworkId() {
        return artworkId;
    }

    public int grid() {
        return grid;
    }

    public Integer t() {
        return t;
    }

    public void ingestImage(String face, BufferedImage src) {
        String f = VoxelAddress.normalizeFace(face);
        BufferedImage q = pixelate(src, grid);
        int[][] cells = faces.get(f);
        boolean[][] mask = masks.get(f);
        String[][] brush = brushes.get(f);
        for (int v = 0; v < grid; v++) {
            for (int u = 0; u < grid; u++) {
                int argb = q.getRGB(u, v);
                cells[v][u] = argb;
                int a = (argb >>> 24) & 0xff;
                mask[v][u] = a > 16;
                brush[v][u] = mask[v][u] ? hex(argb) : null;
            }
        }
    }

    /** Square on the grid is both texture tile and PixelLight brush id. */
    public void stampBrush(String face, int u, int v, String brushId, int argb) {
        String f = VoxelAddress.normalizeFace(face);
        if (u < 0 || v < 0 || u >= grid || v >= grid) {
            return;
        }
        faces.get(f)[v][u] = argb;
        masks.get(f)[v][u] = true;
        brushes.get(f)[v][u] = brushId == null || brushId.isBlank() ? hex(argb) : brushId;
    }

    public int[][] face(String face) {
        return faces.get(VoxelAddress.normalizeFace(face));
    }

    public boolean[][] mask(String face) {
        return masks.get(VoxelAddress.normalizeFace(face));
    }

    public String[][] brushes(String face) {
        return brushes.get(VoxelAddress.normalizeFace(face));
    }

    public void setCell(String face, int u, int v, int argb) {
        String f = VoxelAddress.normalizeFace(face);
        if (u < 0 || v < 0 || u >= grid || v >= grid) {
            return;
        }
        faces.get(f)[v][u] = argb;
        int a = (argb >>> 24) & 0xff;
        masks.get(f)[v][u] = a > 16;
        brushes.get(f)[v][u] = masks.get(f)[v][u] ? hex(argb) : null;
    }

    public int faceHash(String face) {
        int h = 1;
        int[][] cells = face(face);
        boolean[][] m = mask(face);
        for (int v = 0; v < grid; v++) {
            for (int u = 0; u < grid; u++) {
                h = 31 * h + (m[v][u] ? cells[v][u] : 0);
            }
        }
        return h;
    }

    public boolean facesUnique() {
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (String f : VoxelAddress.FACES) {
            if (!faceTouched(f)) {
                return false;
            }
            if (!seen.add(faceHash(f))) {
                return false;
            }
        }
        return true;
    }

    public boolean faceTouched(String face) {
        boolean[][] m = mask(face);
        for (boolean[] row : m) {
            for (boolean b : row) {
                if (b) {
                    return true;
                }
            }
        }
        return false;
    }

    public java.util.List<String> slimRow(String face, int v) {
        java.util.List<String> out = new java.util.ArrayList<>();
        int row = Math.max(0, Math.min(grid - 1, v));
        int[][] cells = this.face(face);
        for (int u = 0; u < grid; u++) {
            out.add(hex(cells[row][u]));
        }
        return out;
    }

    public boolean sixFacesTouched() {
        for (String face : VoxelAddress.FACES) {
            boolean any = false;
            boolean[][] m = masks.get(face);
            for (int v = 0; v < grid && !any; v++) {
                for (int u = 0; u < grid; u++) {
                    if (m[v][u]) {
                        any = true;
                        break;
                    }
                }
            }
            if (!any) {
                return false;
            }
        }
        return true;
    }

    public static BufferedImage pixelate(BufferedImage src, int grid) {
        BufferedImage out = new BufferedImage(grid, grid, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(src, 0, 0, grid, grid, null);
        g.dispose();
        return out;
    }

    public static String hex(int argb) {
        Color c = new Color(argb, true);
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }
}
