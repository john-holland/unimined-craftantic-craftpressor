package com.unimined.craftpressor.voxel;

import java.util.Locale;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Stable lemma-bindable cell: {artworkId}:{face}:{u}:{v}[:t]. */
public final class VoxelAddress {
    public static final String[] FACES = {"up", "down", "north", "south", "east", "west"};

    private static final Pattern PARSE = Pattern.compile(
            "^([^:]+):(up|down|north|south|east|west):(\\d+):(\\d+)(?::t=(\\d+)|:(\\d+))?$",
            Pattern.CASE_INSENSITIVE);

    private final String artworkId;
    private final String face;
    private final int u;
    private final int v;
    private final Integer t;

    public VoxelAddress(String artworkId, String face, int u, int v, Integer t) {
        this.artworkId = Objects.requireNonNull(artworkId, "artworkId");
        this.face = normalizeFace(face);
        this.u = u;
        this.v = v;
        this.t = t;
    }

    public static String normalizeFace(String face) {
        String f = face == null ? "" : face.trim().toLowerCase(Locale.ROOT);
        return switch (f) {
            case "top" -> "up";
            case "bottom" -> "down";
            case "front" -> "north";
            case "back" -> "south";
            case "right" -> "east";
            case "left" -> "west";
            default -> f;
        };
    }

    public static VoxelAddress parse(String raw) {
        Matcher m = PARSE.matcher(raw == null ? "" : raw.trim());
        if (!m.matches()) {
            throw new IllegalArgumentException("Invalid voxel address: " + raw);
        }
        String tRaw = m.group(5) != null ? m.group(5) : m.group(6);
        Integer t = tRaw == null ? null : Integer.valueOf(tRaw);
        return new VoxelAddress(m.group(1), m.group(2), Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)), t);
    }

    public String encode() {
        if (t == null) {
            return artworkId + ":" + face + ":" + u + ":" + v;
        }
        return artworkId + ":" + face + ":" + u + ":" + v + ":t=" + t;
    }

    public String artworkId() {
        return artworkId;
    }

    public String face() {
        return face;
    }

    public int u() {
        return u;
    }

    public int v() {
        return v;
    }

    public OptionalInt t() {
        return t == null ? OptionalInt.empty() : OptionalInt.of(t);
    }

    @Override
    public String toString() {
        return encode();
    }
}
