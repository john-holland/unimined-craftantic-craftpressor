package com.unimined.craftpressor;

import com.unimined.craftpressor.voxel.ConvexTreeSplitter;
import com.unimined.craftpressor.voxel.SixFaceVoxel;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConvexTreeSplitterTest {
    @Test
    void faceLeafDirtyOmitsUnchangedSiblings() {
        SixFaceVoxel a = solidArt("clip", 0xff336699);
        SixFaceVoxel b = solidArt("clip", 0xff336699);
        for (int u = 0; u < 8; u++) {
            b.setCell("north", u, 0, 0xffff00aa);
        }
        List<ConvexTreeSplitter.Node> first = ConvexTreeSplitter.split(a, Map.of());
        Map<String, String> prev = new LinkedHashMap<>();
        first.forEach(n -> prev.put(n.nodeId(), n.contentHash()));
        List<ConvexTreeSplitter.Node> second = ConvexTreeSplitter.split(b, prev);
        Map<String, Boolean> dirty = new LinkedHashMap<>();
        second.forEach(n -> dirty.put(n.nodeId(), n.dirty()));
        assertTrue(dirty.get("body_head_face"));
        assertFalse(dirty.get("body_leftArm"));
        assertFalse(dirty.get("body_rightArm"));
        List<String> payload = ConvexTreeSplitter.dirtyOnly(second).stream()
                .map(ConvexTreeSplitter.Node::nodeId)
                .toList();
        assertTrue(payload.contains("body_head_face"));
        assertFalse(payload.contains("body_leftArm"));
    }

    private static SixFaceVoxel solidArt(String id, int argb) {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                img.setRGB(x, y, argb);
            }
        }
        SixFaceVoxel art = new SixFaceVoxel(id, 16, 0);
        for (String face : new String[] {"up", "down", "north", "south", "east", "west"}) {
            art.ingestImage(face, img);
        }
        return art;
    }
}
