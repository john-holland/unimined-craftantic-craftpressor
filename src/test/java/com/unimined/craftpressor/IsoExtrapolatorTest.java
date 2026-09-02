package com.unimined.craftpressor;

import com.unimined.craftpressor.compressors.VoxelCompressor;
import com.unimined.craftpressor.db.CraftpressorDb;
import com.unimined.craftpressor.voxel.IsoExtrapolator;
import com.unimined.craftpressor.voxel.SixFaceVoxel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IsoExtrapolatorTest {
    @TempDir
    Path tmp;

    @Test
    void doesNotCloneOneImageOntoEveryFace() {
        BufferedImage north = gradient(16, 0xff2244aa);
        Map<String, BufferedImage> uploaded = new LinkedHashMap<>();
        uploaded.put("north", north);
        IsoExtrapolator.Result r = IsoExtrapolator.extrapolate(
                "shot", 16, null, uploaded, List.of(), Set.of());
        assertEquals("uploaded", r.faceOrigin().get("north"));
        assertEquals("extrapolated", r.faceOrigin().get("east"));
        assertNotEquals(r.art().faceHash("north"), r.art().faceHash("east"));
    }

    @Test
    void acceptedExtrapolatedMarksComplete() {
        BufferedImage north = solid(16, 0xff882222);
        IsoExtrapolator.Result r = IsoExtrapolator.extrapolate(
                "shot", 16, null, Map.of("north", north), List.of(),
                Set.of("east", "west", "south", "up", "down"));
        assertTrue(r.sixFaceComplete());
    }

    @Test
    void warpUsesCommonPoints() {
        BufferedImage north = solid(16, 0xffff0000);
        BufferedImage east = solid(16, 0xff00ff00);
        List<IsoExtrapolator.CommonPoint> pts = List.of(
                pt("a", "north", 0, 0, "south", 0, 0),
                pt("b", "north", 15, 0, "south", 15, 0),
                pt("c", "north", 0, 15, "south", 0, 15));
        IsoExtrapolator.Result r = IsoExtrapolator.extrapolate(
                "shot", 16, null, Map.of("north", north, "east", east), pts, Set.of());
        assertEquals("uploaded", r.faceOrigin().get("north"));
        assertEquals("uploaded", r.faceOrigin().get("east"));
        assertEquals("extrapolated", r.faceOrigin().get("south"));
        assertTrue(r.art().faceTouched("south"));
    }

    @Test
    void compressorCanSkipNeighborClone() throws Exception {
        BufferedImage img = solid(16, 0xff112233);
        Path png = tmp.resolve("only-north.png");
        ImageIO.write(img, "png", png.toFile());
        try (CraftpressorDb db = new CraftpressorDb(tmp.resolve("t.db"))) {
            VoxelCompressor c = new VoxelCompressor(db);
            c.compress(png, "screenshot", "solo", "north", null, 8, false);
            SixFaceVoxel check = new SixFaceVoxel("solo", 8, null);
            int masked = 0;
            for (Map<String, Object> row : db.listVoxelAddresses("solo", null)) {
                if (Boolean.TRUE.equals(row.get("mask")) && "north".equals(row.get("face"))) {
                    masked++;
                }
            }
            assertTrue(masked > 0);
            long otherMasked = db.listVoxelAddresses("solo", null).stream()
                    .filter(row -> Boolean.TRUE.equals(row.get("mask")) && !"north".equals(row.get("face")))
                    .count();
            assertEquals(0, otherMasked);
            assertFalse(check.sixFacesTouched());
        }
    }

    private static IsoExtrapolator.CommonPoint pt(
            String id, String f1, double u1, double v1, String f2, double u2, double v2) {
        return new IsoExtrapolator.CommonPoint(id, id, "block_corner", List.of(
                new IsoExtrapolator.View(f1, u1, v1, u1, v1),
                new IsoExtrapolator.View(f2, u2, v2, u2, v2)), 0.0, 0.0, 0.0);
    }

    private static BufferedImage solid(int n, int argb) {
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                img.setRGB(x, y, argb);
            }
        }
        return img;
    }

    private static BufferedImage gradient(int n, int base) {
        BufferedImage img = new BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int r = Math.min(255, ((base >> 16) & 0xff) + x * 8);
                int g = Math.min(255, ((base >> 8) & 0xff) + y * 8);
                int b = base & 0xff;
                img.setRGB(x, y, 0xff000000 | (r << 16) | (g << 8) | b);
            }
        }
        return img;
    }
}
