package com.unimined.craftpressor.voxel;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fills missing Minecraft cube faces from uploaded screenshots and common points.
 * Does not clone one image onto every face.
 */
public final class IsoExtrapolator {
    public record View(String face, double u, double v, double xPx, double yPx) {}

    public record CommonPoint(
            String pointId,
            String label,
            String kind,
            List<View> views,
            Double x,
            Double y,
            Double z) {}

    public record Result(
            SixFaceVoxel art,
            Map<String, String> faceOrigin,
            boolean sixFaceComplete,
            Map<String, List<String>> slimNeighbors) {}

    private IsoExtrapolator() {}

    public static Result extrapolate(
            String artworkId,
            int grid,
            Integer t,
            Map<String, BufferedImage> uploaded,
            List<CommonPoint> points,
            Set<String> acceptedExtrapolated) {
        SixFaceVoxel art = new SixFaceVoxel(artworkId, grid, t);
        Map<String, String> origin = new LinkedHashMap<>();
        Map<String, BufferedImage> known = new LinkedHashMap<>();
        java.util.Set<String> filled = new java.util.LinkedHashSet<>();
        for (String face : VoxelAddress.FACES) {
            BufferedImage img = uploaded == null ? null : uploaded.get(face);
            if (img != null) {
                art.ingestImage(face, img);
                origin.put(face, "uploaded");
                known.put(face, img);
                filled.add(face);
            } else {
                origin.put(face, "empty");
            }
        }
        boolean progress = true;
        while (progress) {
            progress = false;
            for (String face : VoxelAddress.FACES) {
                if (!"empty".equals(origin.get(face))) {
                    continue;
                }
                String neighbor = firstKnownNeighbor(face, filled);
                if (neighbor == null) {
                    continue;
                }
                BufferedImage srcImg = known.get(neighbor);
                if (srcImg != null && warpFromPoints(art, face, neighbor, srcImg, points, grid)) {
                    origin.put(face, "extrapolated");
                } else {
                    fillFromSharedEdge(art, face, neighbor, grid);
                    origin.put(face, "extrapolated");
                }
                filled.add(face);
                progress = true;
            }
        }
        Map<String, List<String>> slim = new LinkedHashMap<>();
        for (String face : VoxelAddress.FACES) {
            slim.put(face, art.slimRow(face, 0));
        }
        boolean unique = art.facesUnique();
        boolean accepted = acceptedExtrapolated != null && acceptedExtrapolated.containsAll(extrapolatedFaces(origin));
        boolean complete = art.sixFacesTouched() && (unique || accepted);
        return new Result(art, origin, complete, slim);
    }

    private static List<String> extrapolatedFaces(Map<String, String> origin) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : origin.entrySet()) {
            if ("extrapolated".equals(e.getValue())) {
                out.add(e.getKey());
            }
        }
        return out;
    }

    private static String firstKnownNeighbor(String face, Set<String> known) {
        for (String n : neighbors(face)) {
            if (known.contains(n)) {
                return n;
            }
        }
        return null;
    }

    static String[] neighbors(String face) {
        return switch (face) {
            case "north" -> new String[] {"east", "west", "up", "down"};
            case "south" -> new String[] {"east", "west", "up", "down"};
            case "east" -> new String[] {"north", "south", "up", "down"};
            case "west" -> new String[] {"north", "south", "up", "down"};
            case "up" -> new String[] {"north", "south", "east", "west"};
            case "down" -> new String[] {"north", "south", "east", "west"};
            default -> new String[] {};
        };
    }

    private static boolean warpFromPoints(
            SixFaceVoxel art,
            String dest,
            String src,
            BufferedImage srcImg,
            List<CommonPoint> points,
            int grid) {
        List<double[]> from = new ArrayList<>();
        List<double[]> to = new ArrayList<>();
        if (points != null) {
            for (CommonPoint p : points) {
                View sv = viewOn(p, src);
                View dv = viewOn(p, dest);
                if (sv != null && dv != null) {
                    from.add(new double[] {sv.u(), sv.v()});
                    to.add(new double[] {dv.u(), dv.v()});
                }
            }
        }
        if (from.size() < 3) {
            return false;
        }
        double[] a = affine(from.get(0), from.get(1), from.get(2), to.get(0), to.get(1), to.get(2));
        if (a == null) {
            return false;
        }
        BufferedImage q = SixFaceVoxel.pixelate(srcImg, grid);
        for (int v = 0; v < grid; v++) {
            for (int u = 0; u < grid; u++) {
                double[] srcUv = applyAffineInverse(a, u, v);
                int su = (int) Math.round(srcUv[0]);
                int sv = (int) Math.round(srcUv[1]);
                if (su >= 0 && sv >= 0 && su < grid && sv < grid) {
                    art.setCell(dest, u, v, q.getRGB(su, sv));
                }
            }
        }
        return art.faceTouched(dest);
    }

    private static View viewOn(CommonPoint p, String face) {
        if (p == null || p.views() == null) {
            return null;
        }
        for (View v : p.views()) {
            if (face.equals(VoxelAddress.normalizeFace(v.face()))) {
                return v;
            }
        }
        return null;
    }

    static void fillFromSharedEdge(SixFaceVoxel art, String dest, String src, int grid) {
        int[][] cells = art.face(src);
        boolean[][] mask = art.mask(src);
        for (int i = 0; i < grid; i++) {
            int argb = sampleEdge(cells, mask, sharedSrc(src, dest, i, grid), grid);
            for (int j = 0; j < grid; j++) {
                int[] destUv = sharedDest(src, dest, i, grid);
                int u = destUv[2] == 0 ? j : destUv[0];
                int v = destUv[2] == 1 ? j : destUv[1];
                art.setCell(dest, u, v, argb);
            }
        }
    }

    private static int sampleEdge(int[][] cells, boolean[][] mask, int[] uv, int grid) {
        int u = Math.max(0, Math.min(grid - 1, uv[0]));
        int v = Math.max(0, Math.min(grid - 1, uv[1]));
        if (mask[v][u]) {
            return cells[v][u];
        }
        for (int y = 0; y < grid; y++) {
            for (int x = 0; x < grid; x++) {
                if (mask[y][x]) {
                    return cells[y][x];
                }
            }
        }
        return cells[v][u];
    }

    /** Returns {u, v} on src along the shared edge. */
    static int[] sharedSrc(String src, String dest, int i, int grid) {
        int last = grid - 1;
        return switch (src + ">" + dest) {
            case "north>east", "south>west" -> new int[] {last, i};
            case "north>west", "south>east" -> new int[] {0, i};
            case "north>up", "south>down" -> new int[] {i, 0};
            case "north>down", "south>up" -> new int[] {i, last};
            case "east>north", "west>south" -> new int[] {0, i};
            case "east>south", "west>north" -> new int[] {last, i};
            case "east>up", "west>up" -> new int[] {i, 0};
            case "east>down", "west>down" -> new int[] {i, last};
            case "up>north", "down>south" -> new int[] {i, last};
            case "up>south", "down>north" -> new int[] {i, 0};
            case "up>east", "down>east" -> new int[] {last, i};
            case "up>west", "down>west" -> new int[] {0, i};
            default -> new int[] {i, 0};
        };
    }

    /** Returns {fixedU or 0, fixedV or 0, axis} where axis 0 = vary u, 1 = vary v. */
    static int[] sharedDest(String src, String dest, int i, int grid) {
        int last = grid - 1;
        return switch (src + ">" + dest) {
            case "north>east", "south>east" -> new int[] {0, i, 1};
            case "north>west", "south>west" -> new int[] {last, i, 1};
            case "north>up", "south>up" -> new int[] {i, last, 0};
            case "north>down", "south>down" -> new int[] {i, 0, 0};
            case "east>north", "west>north" -> new int[] {last, i, 1};
            case "east>south", "west>south" -> new int[] {0, i, 1};
            case "east>up", "west>up" -> new int[] {last, i, 1};
            case "east>down", "west>down" -> new int[] {last, i, 1};
            case "up>north", "down>north" -> new int[] {i, 0, 0};
            case "up>south", "down>south" -> new int[] {i, last, 0};
            case "up>east", "down>east" -> new int[] {last, i, 1};
            case "up>west", "down>west" -> new int[] {0, i, 1};
            default -> new int[] {i, 0, 0};
        };
    }

    static double[] affine(double[] f0, double[] f1, double[] f2, double[] t0, double[] t1, double[] t2) {
        double[][] m = {
            {f0[0], f0[1], 1, 0, 0, 0, t0[0]},
            {0, 0, 0, f0[0], f0[1], 1, t0[1]},
            {f1[0], f1[1], 1, 0, 0, 0, t1[0]},
            {0, 0, 0, f1[0], f1[1], 1, t1[1]},
            {f2[0], f2[1], 1, 0, 0, 0, t2[0]},
            {0, 0, 0, f2[0], f2[1], 1, t2[1]}
        };
        return solve(m);
    }

    static double[] applyAffineInverse(double[] a, double x, double y) {
        double det = a[0] * a[4] - a[1] * a[3];
        if (Math.abs(det) < 1e-9) {
            return new double[] {x, y};
        }
        double inv0 = a[4] / det;
        double inv1 = -a[1] / det;
        double inv3 = -a[3] / det;
        double inv4 = a[0] / det;
        double dx = x - a[2];
        double dy = y - a[5];
        return new double[] {inv0 * dx + inv1 * dy, inv3 * dx + inv4 * dy};
    }

    private static double[] solve(double[][] a) {
        int n = 6;
        for (int col = 0; col < n; col++) {
            int pivot = col;
            for (int r = col + 1; r < n; r++) {
                if (Math.abs(a[r][col]) > Math.abs(a[pivot][col])) {
                    pivot = r;
                }
            }
            if (Math.abs(a[pivot][col]) < 1e-9) {
                return null;
            }
            double[] tmp = a[col];
            a[col] = a[pivot];
            a[pivot] = tmp;
            double div = a[col][col];
            for (int c = col; c <= n; c++) {
                a[col][c] /= div;
            }
            for (int r = 0; r < n; r++) {
                if (r == col) {
                    continue;
                }
                double f = a[r][col];
                for (int c = col; c <= n; c++) {
                    a[r][c] -= f * a[col][c];
                }
            }
        }
        double[] x = new double[n];
        for (int i = 0; i < n; i++) {
            x[i] = a[i][n];
        }
        return x;
    }
}
