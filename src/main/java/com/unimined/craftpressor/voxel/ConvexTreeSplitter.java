package com.unimined.craftpressor.voxel;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Convex-ish partition of a six-face voxel into Steve-like load branches.
 * Animation compares node hashes so only dirty leaves reload.
 */
public final class ConvexTreeSplitter {
    public static final String[] PATHS = {
            "body",
            "body/torso",
            "body/head",
            "body/head/face",
            "body/leftArm",
            "body/rightArm",
            "body/leftLeg",
            "body/rightLeg"
    };

    public record Node(
            String nodeId,
            String parentId,
            String quadPath,
            List<int[]> hull,
            String contentHash,
            boolean dirty,
            List<String> cellAddresses) {}

    private ConvexTreeSplitter() {}

    public static List<Node> split(SixFaceVoxel art, Map<String, String> previousHashes) {
        Map<String, List<String>> cells = new LinkedHashMap<>();
        Map<String, StringBuilder> hashes = new LinkedHashMap<>();
        for (String path : PATHS) {
            cells.put(path, new ArrayList<>());
            hashes.put(path, new StringBuilder());
        }
        for (String face : VoxelAddress.FACES) {
            int[][] px = art.face(face);
            boolean[][] mask = art.mask(face);
            for (int v = 0; v < art.grid(); v++) {
                for (int u = 0; u < art.grid(); u++) {
                    String path = assign(face, u, v, art.grid());
                    VoxelAddress addr = new VoxelAddress(art.artworkId(), face, u, v, art.t());
                    cells.get(path).add(addr.encode());
                    hashes.get(path).append(mask[v][u] ? px[v][u] : 0).append(',');
                    rollup(hashes, path, mask[v][u] ? px[v][u] : 0);
                }
            }
        }
        List<Node> out = new ArrayList<>();
        for (String path : PATHS) {
            String hash = sha1(hashes.get(path).toString());
            String prev = previousHashes == null ? null : previousHashes.get(nodeId(path));
            boolean dirty = prev == null || !prev.equals(hash);
            out.add(new Node(
                    nodeId(path),
                    parentOf(path),
                    path,
                    hullFor(path),
                    hash,
                    dirty,
                    cells.get(path)));
        }
        return out;
    }

    public static List<Node> dirtyOnly(List<Node> nodes) {
        List<Node> out = new ArrayList<>();
        for (Node n : nodes) {
            if (n.dirty()) {
                out.add(n);
            }
        }
        return out;
    }

    static String assign(String face, int u, int v, int grid) {
        int q = Math.max(1, grid / 4);
        int half = grid / 2;
        if ("north".equals(face) && v < q) {
            return "body/head/face";
        }
        if (("north".equals(face) || "up".equals(face)) && v < half) {
            return "body/head";
        }
        if ("west".equals(face) && u < half) {
            return "body/leftArm";
        }
        if ("east".equals(face) && u >= half) {
            return "body/rightArm";
        }
        if ("down".equals(face) || (("north".equals(face) || "south".equals(face)) && v >= grid - q)) {
            return u < half ? "body/leftLeg" : "body/rightLeg";
        }
        return "body/torso";
    }

    static String nodeId(String path) {
        return path.replace('/', '_');
    }

    static String parentOf(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? null : nodeId(path.substring(0, slash));
    }

    private static void rollup(Map<String, StringBuilder> hashes, String path, int value) {
        String walk = path;
        while (true) {
            int slash = walk.lastIndexOf('/');
            if (slash < 0) {
                hashes.get("body").append(value).append(',');
                return;
            }
            walk = walk.substring(0, slash);
            hashes.get(walk).append(value).append(',');
        }
    }

    private static List<int[]> hullFor(String path) {
        return switch (path) {
            case "body" -> List.of(new int[] {0, 0, 0}, new int[] {16, 0, 0}, new int[] {16, 32, 0}, new int[] {0, 32, 0});
            case "body/head", "body/head/face" -> List.of(
                    new int[] {4, 24, 4}, new int[] {12, 24, 4}, new int[] {12, 32, 12}, new int[] {4, 32, 12});
            case "body/torso" -> List.of(new int[] {4, 12, 6}, new int[] {12, 12, 6}, new int[] {12, 24, 10}, new int[] {4, 24, 10});
            case "body/leftArm" -> List.of(new int[] {0, 12, 6}, new int[] {4, 12, 6}, new int[] {4, 24, 10}, new int[] {0, 24, 10});
            case "body/rightArm" -> List.of(new int[] {12, 12, 6}, new int[] {16, 12, 6}, new int[] {16, 24, 10}, new int[] {12, 24, 10});
            case "body/leftLeg" -> List.of(new int[] {4, 0, 6}, new int[] {8, 0, 6}, new int[] {8, 12, 10}, new int[] {4, 12, 10});
            case "body/rightLeg" -> List.of(new int[] {8, 0, 6}, new int[] {12, 0, 6}, new int[] {12, 12, 10}, new int[] {8, 12, 10});
            default -> List.of();
        };
    }

    private static String sha1(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return Integer.toHexString(raw.hashCode());
        }
    }
}
