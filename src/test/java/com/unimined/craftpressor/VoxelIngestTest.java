package com.unimined.craftpressor;

import com.unimined.craftpressor.db.CraftpressorDb;
import com.unimined.craftpressor.voxel.SixFaceVoxel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoxelIngestTest {
    @TempDir
    Path tmp;

    @Test
    void storesSixFacesPerFrame() throws Exception {
        BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                img.setRGB(x, y, 0xff228822);
            }
        }
        SixFaceVoxel art = new SixFaceVoxel("clip", 8, 0);
        for (String face : new String[] {"up", "down", "north", "south", "east", "west"}) {
            art.ingestImage(face, img);
        }
        assertTrue(art.sixFacesTouched());
        try (CraftpressorDb db = new CraftpressorDb(tmp.resolve("t.db"))) {
            db.storeVoxelArt(art, "video");
            assertEquals(8 * 8 * 6, db.queryTable("voxel_addresses", 500).size());
        }
    }
}
