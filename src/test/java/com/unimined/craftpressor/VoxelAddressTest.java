package com.unimined.craftpressor;

import com.unimined.craftpressor.voxel.VoxelAddress;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoxelAddressTest {
    @Test
    void roundTripWithFrame() {
        VoxelAddress a = VoxelAddress.parse("demo:north:4:7:t=3");
        assertEquals("demo", a.artworkId());
        assertEquals("north", a.face());
        assertEquals(4, a.u());
        assertEquals(7, a.v());
        assertEquals(3, a.t().orElseThrow());
        assertEquals("demo:north:4:7:t=3", a.encode());
    }

    @Test
    void pixellightViewAliases() {
        assertEquals("up", VoxelAddress.normalizeFace("Top"));
        assertEquals("east", VoxelAddress.normalizeFace("right"));
    }

    @Test
    void stillHasNoT() {
        assertTrue(VoxelAddress.parse("oak:up:0:0").t().isEmpty());
    }
}
