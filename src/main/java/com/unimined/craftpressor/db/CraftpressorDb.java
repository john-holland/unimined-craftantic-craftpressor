package com.unimined.craftpressor.db;

import com.unimined.craftpressor.voxel.SixFaceVoxel;
import com.unimined.craftpressor.voxel.VoxelAddress;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CraftpressorDb implements AutoCloseable {
    private final Path dbPath;
    private final Connection conn;

    public CraftpressorDb(Path dbPath) throws SQLException {
        this.dbPath = dbPath.toAbsolutePath();
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            throw new SQLException(e);
        }
        this.conn = DriverManager.getConnection("jdbc:sqlite:" + this.dbPath);
        migrate();
    }

    public void migrate() {
        try (InputStream in = CraftpressorDb.class.getResourceAsStream("/db/migration/V1__init.sql")) {
            if (in == null) {
                throw new IllegalStateException("missing V1__init.sql");
            }
            String sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            try (var st = conn.createStatement()) {
                for (String part : sql.split(";")) {
                    String stmt = part.trim();
                    if (!stmt.isEmpty()) {
                        st.execute(stmt);
                    }
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("schema migrate failed", e);
        }
    }

    public Connection connection() {
        return conn;
    }

    public Path path() {
        return dbPath;
    }

    public long insertRun(String mediaType, String inputRef, String outputHash, String configJson) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO compression_runs (media_type, input_ref, output_hash, config_json) VALUES (?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, mediaType);
            ps.setString(2, inputRef);
            ps.setString(3, outputHash);
            ps.setString(4, configJson);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : -1;
            }
        }
    }

    public void storeVoxelArt(SixFaceVoxel art, String sourceKind) throws SQLException {
        conn.setAutoCommit(false);
        try {
            try (PreparedStatement ps = conn.prepareStatement(
                    """
                    INSERT INTO voxel_art (artwork_id, source_kind, faces_json, six_face_complete)
                    VALUES (?, ?, '{}', ?)
                    ON CONFLICT(artwork_id) DO UPDATE SET six_face_complete = excluded.six_face_complete
                    """)) {
                ps.setString(1, art.artworkId());
                ps.setString(2, sourceKind);
                ps.setInt(3, art.sixFacesTouched() ? 1 : 0);
                ps.executeUpdate();
            }
            try (PreparedStatement del = conn.prepareStatement(
                    "DELETE FROM voxel_addresses WHERE artwork_id = ? AND (t IS ? OR t = ?)")) {
                del.setString(1, art.artworkId());
                if (art.t() == null) {
                    del.setNull(2, java.sql.Types.INTEGER);
                    del.setNull(3, java.sql.Types.INTEGER);
                } else {
                    del.setInt(2, art.t());
                    del.setInt(3, art.t());
                }
                del.executeUpdate();
            }
            try (PreparedStatement addr = conn.prepareStatement(
                    """
                    INSERT INTO voxel_addresses
                      (address, artwork_id, face, u, v, t, color_hex, brush_id, mask, residual_score)
                    VALUES (?,?,?,?,?,?,?,?,?,?)
                    """);
                 PreparedStatement chunk = conn.prepareStatement(
                    """
                    INSERT INTO semantic_chunks
                      (media_type, chunk_key, description_text, artwork_id, face, u, v, t)
                    VALUES ('voxel_art', ?, ?, ?, ?, ?, ?, ?)
                    """);
                 PreparedStatement kernel = conn.prepareStatement(
                    "INSERT INTO unique_kernels (chunk_id, status, unique_chunk_ref) VALUES (last_insert_rowid(), ?, ?)")) {
                for (String face : VoxelAddress.FACES) {
                    int[][] cells = art.face(face);
                    boolean[][] mask = art.mask(face);
                    String[][] brushes = art.brushes(face);
                    for (int v = 0; v < art.grid(); v++) {
                        for (int u = 0; u < art.grid(); u++) {
                            VoxelAddress a = new VoxelAddress(art.artworkId(), face, u, v, art.t());
                            String hex = SixFaceVoxel.hex(cells[v][u]);
                            addr.setString(1, a.encode());
                            addr.setString(2, art.artworkId());
                            addr.setString(3, face);
                            addr.setInt(4, u);
                            addr.setInt(5, v);
                            if (art.t() == null) {
                                addr.setNull(6, java.sql.Types.INTEGER);
                            } else {
                                addr.setInt(6, art.t());
                            }
                            addr.setString(7, hex);
                            addr.setString(8, brushes[v][u]);
                            addr.setInt(9, mask[v][u] ? 1 : 0);
                            double residual = mask[v][u] ? entropyHint(cells[v][u]) : 0;
                            addr.setDouble(10, residual);
                            addr.executeUpdate();

                            chunk.setString(1, a.encode());
                            chunk.setString(2, "face=" + face + " pixelated cell");
                            chunk.setString(3, art.artworkId());
                            chunk.setString(4, face);
                            chunk.setInt(5, u);
                            chunk.setInt(6, v);
                            if (art.t() == null) {
                                chunk.setNull(7, java.sql.Types.INTEGER);
                            } else {
                                chunk.setInt(7, art.t());
                            }
                            chunk.executeUpdate();
                            if (residual >= 0.55) {
                                kernel.setString(1, residual >= 0.8 ? "flagged_research" : "compressed");
                                kernel.setString(2, a.encode() + ":" + String.format("%.3f", residual));
                                kernel.executeUpdate();
                            }
                        }
                    }
                }
            }
            conn.commit();
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    public Map<String, Object> upsertVoxelCell(
            String artworkId,
            String face,
            int u,
            int v,
            Integer t,
            String colorHex,
            String brushId)
            throws SQLException {
        String f = VoxelAddress.normalizeFace(face);
        VoxelAddress a = new VoxelAddress(artworkId, f, u, v, t);
        try (PreparedStatement art = conn.prepareStatement(
                """
                INSERT INTO voxel_art (artwork_id, source_kind, faces_json, six_face_complete)
                VALUES (?, 'stamp', '{}', 0)
                ON CONFLICT(artwork_id) DO NOTHING
                """)) {
            art.setString(1, artworkId);
            art.executeUpdate();
        }
        try (PreparedStatement ps = conn.prepareStatement(
                """
                INSERT INTO voxel_addresses
                  (address, artwork_id, face, u, v, t, color_hex, brush_id, mask, residual_score)
                VALUES (?,?,?,?,?,?,?,?,1,0.2)
                ON CONFLICT(address) DO UPDATE SET
                  color_hex = excluded.color_hex,
                  brush_id = excluded.brush_id,
                  mask = 1
                """)) {
            ps.setString(1, a.encode());
            ps.setString(2, artworkId);
            ps.setString(3, f);
            ps.setInt(4, u);
            ps.setInt(5, v);
            if (t == null) {
                ps.setNull(6, java.sql.Types.INTEGER);
            } else {
                ps.setInt(6, t);
            }
            ps.setString(7, colorHex);
            ps.setString(8, brushId == null || brushId.isBlank() ? colorHex : brushId);
            ps.executeUpdate();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("address", a.encode());
        out.put("artworkId", artworkId);
        out.put("face", f);
        out.put("u", u);
        out.put("v", v);
        out.put("t", t);
        out.put("colorHex", colorHex);
        out.put("brushId", brushId == null || brushId.isBlank() ? colorHex : brushId);
        return out;
    }

    public List<Map<String, Object>> queryTable(String table, int limit) throws SQLException {
        if (!table.matches("[a-z_]+")) {
            throw new IllegalArgumentException("table");
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM " + table + " LIMIT " + Math.max(1, limit))) {
            int cols = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 1; i <= cols; i++) {
                    row.put(rs.getMetaData().getColumnLabel(i), rs.getObject(i));
                }
                rows.add(row);
            }
        }
        return rows;
    }

    public Map<String, Object> upsertArtworkMedia(
            String artworkId,
            int t,
            String kind,
            String mime,
            Integer width,
            Integer height,
            byte[] blob,
            String granularityJson)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                """
                INSERT INTO artwork_media
                  (artwork_id, t, kind, mime, width, height, blob, granularity_json)
                VALUES (?,?,?,?,?,?,?,?)
                ON CONFLICT(artwork_id, t, kind) DO UPDATE SET
                  mime = excluded.mime,
                  width = excluded.width,
                  height = excluded.height,
                  blob = excluded.blob,
                  granularity_json = excluded.granularity_json
                """)) {
            ps.setString(1, artworkId);
            ps.setInt(2, t);
            ps.setString(3, kind);
            ps.setString(4, mime);
            if (width == null) {
                ps.setNull(5, java.sql.Types.INTEGER);
            } else {
                ps.setInt(5, width);
            }
            if (height == null) {
                ps.setNull(6, java.sql.Types.INTEGER);
            } else {
                ps.setInt(6, height);
            }
            ps.setBytes(7, blob);
            ps.setString(8, granularityJson);
            ps.executeUpdate();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("artworkId", artworkId);
        out.put("t", t);
        out.put("kind", kind);
        out.put("mime", mime);
        out.put("width", width);
        out.put("height", height);
        out.put("bytes", blob == null ? 0 : blob.length);
        out.put("granularityJson", granularityJson);
        return out;
    }

    public Map<String, Object> getArtworkMedia(String artworkId, int t, String kind) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT artwork_id, t, kind, mime, width, height, blob, granularity_json, created_at "
                        + "FROM artwork_media WHERE artwork_id = ? AND t = ? AND kind = ?")) {
            ps.setString(1, artworkId);
            ps.setInt(2, t);
            ps.setString(3, kind);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("artworkId", rs.getString("artwork_id"));
                row.put("t", rs.getInt("t"));
                row.put("kind", rs.getString("kind"));
                row.put("mime", rs.getString("mime"));
                row.put("width", rs.getObject("width"));
                row.put("height", rs.getObject("height"));
                row.put("blob", rs.getBytes("blob"));
                row.put("granularityJson", rs.getString("granularity_json"));
                row.put("createdAt", rs.getString("created_at"));
                return row;
            }
        }
    }

    public List<Map<String, Object>> listArtworkMedia(String artworkId) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT artwork_id, t, kind, mime, width, height, length(blob) AS bytes, granularity_json, created_at "
                        + "FROM artwork_media WHERE artwork_id = ? ORDER BY t, kind")) {
            ps.setString(1, artworkId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("artworkId", rs.getString("artwork_id"));
                    row.put("t", rs.getInt("t"));
                    row.put("kind", rs.getString("kind"));
                    row.put("mime", rs.getString("mime"));
                    row.put("width", rs.getObject("width"));
                    row.put("height", rs.getObject("height"));
                    row.put("bytes", rs.getObject("bytes"));
                    row.put("granularityJson", rs.getString("granularity_json"));
                    row.put("createdAt", rs.getString("created_at"));
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    private static double entropyHint(int argb) {
        int r = (argb >> 16) & 0xff;
        int g = (argb >> 8) & 0xff;
        int b = argb & 0xff;
        double spread = (Math.abs(r - g) + Math.abs(g - b) + Math.abs(b - r)) / (255.0 * 3.0);
        return Math.min(1.0, 0.2 + spread);
    }

    @Override
    public void close() throws SQLException {
        conn.close();
    }
}
