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
        applySqlResource("/db/migration/V1__init.sql");
        applySqlResource("/db/migration/V2__iso_tree.sql");
        applySqlResource("/db/migration/V3__lemma_flags.sql");
        applySqlResource("/db/migration/V4__mesh_rig.sql");
    }

    private void applySqlResource(String resource) {
        try (InputStream in = CraftpressorDb.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("missing " + resource);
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
            throw new IllegalStateException("schema migrate failed: " + resource, e);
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

    public void upsertIsoPoint(
            String id,
            String artworkId,
            String pointId,
            String label,
            String kind,
            String viewsJson,
            Double x,
            Double y,
            Double z)
            throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                """
                INSERT INTO iso_common_points
                  (id, artwork_id, point_id, label, kind, views_json, x, y, z)
                VALUES (?,?,?,?,?,?,?,?,?)
                ON CONFLICT(artwork_id, point_id) DO UPDATE SET
                  label = excluded.label,
                  kind = excluded.kind,
                  views_json = excluded.views_json,
                  x = excluded.x,
                  y = excluded.y,
                  z = excluded.z
                """)) {
            ps.setString(1, id);
            ps.setString(2, artworkId);
            ps.setString(3, pointId);
            ps.setString(4, label);
            ps.setString(5, kind);
            ps.setString(6, viewsJson);
            if (x == null) {
                ps.setNull(7, java.sql.Types.REAL);
            } else {
                ps.setDouble(7, x);
            }
            if (y == null) {
                ps.setNull(8, java.sql.Types.REAL);
            } else {
                ps.setDouble(8, y);
            }
            if (z == null) {
                ps.setNull(9, java.sql.Types.REAL);
            } else {
                ps.setDouble(9, z);
            }
            ps.executeUpdate();
        }
    }

    public List<Map<String, Object>> listIsoPoints(String artworkId) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id, artwork_id, point_id, label, kind, views_json, x, y, z, created_at "
                        + "FROM iso_common_points WHERE artwork_id = ? ORDER BY point_id")) {
            ps.setString(1, artworkId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getString("id"));
                    row.put("artworkId", rs.getString("artwork_id"));
                    row.put("pointId", rs.getString("point_id"));
                    row.put("label", rs.getString("label"));
                    row.put("kind", rs.getString("kind"));
                    row.put("viewsJson", rs.getString("views_json"));
                    row.put("x", rs.getObject("x"));
                    row.put("y", rs.getObject("y"));
                    row.put("z", rs.getObject("z"));
                    row.put("createdAt", rs.getString("created_at"));
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    public void replaceAnimTree(String artworkId, int t, List<Map<String, Object>> nodes) throws SQLException {
        conn.setAutoCommit(false);
        try {
            try (PreparedStatement del = conn.prepareStatement(
                    "DELETE FROM anim_tree_nodes WHERE artwork_id = ? AND t = ?")) {
                del.setString(1, artworkId);
                del.setInt(2, t);
                del.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    """
                    INSERT INTO anim_tree_nodes
                      (id, artwork_id, t, node_id, parent_id, quad_path, hull_json, mesh_blob_ref, content_hash, dirty)
                    VALUES (?,?,?,?,?,?,?,?,?,?)
                    """)) {
                for (Map<String, Object> n : nodes) {
                    ps.setString(1, String.valueOf(n.get("id")));
                    ps.setString(2, artworkId);
                    ps.setInt(3, t);
                    ps.setString(4, String.valueOf(n.get("nodeId")));
                    Object parent = n.get("parentId");
                    if (parent == null) {
                        ps.setNull(5, java.sql.Types.VARCHAR);
                    } else {
                        ps.setString(5, String.valueOf(parent));
                    }
                    ps.setString(6, String.valueOf(n.get("quadPath")));
                    ps.setString(7, n.get("hullJson") == null ? null : String.valueOf(n.get("hullJson")));
                    ps.setString(8, n.get("meshBlobRef") == null ? null : String.valueOf(n.get("meshBlobRef")));
                    ps.setString(9, n.get("contentHash") == null ? null : String.valueOf(n.get("contentHash")));
                    ps.setInt(10, Boolean.TRUE.equals(n.get("dirty")) ? 1 : 0);
                    ps.executeUpdate();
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

    public List<Map<String, Object>> listAnimTree(String artworkId, int t) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT id, artwork_id, t, node_id, parent_id, quad_path, hull_json, mesh_blob_ref, content_hash, dirty "
                        + "FROM anim_tree_nodes WHERE artwork_id = ? AND t = ? ORDER BY quad_path")) {
            ps.setString(1, artworkId);
            ps.setInt(2, t);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", rs.getString("id"));
                    row.put("artworkId", rs.getString("artwork_id"));
                    row.put("t", rs.getInt("t"));
                    row.put("nodeId", rs.getString("node_id"));
                    row.put("parentId", rs.getString("parent_id"));
                    row.put("quadPath", rs.getString("quad_path"));
                    row.put("hullJson", rs.getString("hull_json"));
                    row.put("meshBlobRef", rs.getString("mesh_blob_ref"));
                    row.put("contentHash", rs.getString("content_hash"));
                    row.put("dirty", rs.getInt("dirty") == 1);
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    public void upsertJoinSpec(String artworkId, int t, String specJson) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                """
                INSERT INTO iso_join_specs (artwork_id, t, spec_json) VALUES (?,?,?)
                ON CONFLICT(artwork_id, t) DO UPDATE SET spec_json = excluded.spec_json
                """)) {
            ps.setString(1, artworkId);
            ps.setInt(2, t);
            ps.setString(3, specJson);
            ps.executeUpdate();
        }
    }

    public String getJoinSpec(String artworkId, int t) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT spec_json FROM iso_join_specs WHERE artwork_id = ? AND t = ?")) {
            ps.setString(1, artworkId);
            ps.setInt(2, t);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    public List<Map<String, Object>> listVoxelAddresses(String artworkId, Integer t) throws SQLException {
        List<Map<String, Object>> rows = new ArrayList<>();
        String sql = t == null
                ? "SELECT address, face, u, v, t, color_hex, brush_id, mask FROM voxel_addresses WHERE artwork_id = ?"
                : "SELECT address, face, u, v, t, color_hex, brush_id, mask FROM voxel_addresses WHERE artwork_id = ? AND t = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, artworkId);
            if (t != null) {
                ps.setInt(2, t);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("address", rs.getString("address"));
                    row.put("face", rs.getString("face"));
                    row.put("u", rs.getInt("u"));
                    row.put("v", rs.getInt("v"));
                    row.put("t", rs.getObject("t"));
                    row.put("colorHex", rs.getString("color_hex"));
                    row.put("brushId", rs.getString("brush_id"));
                    row.put("mask", rs.getInt("mask") == 1);
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    public void updateChunkTree(String chunkKey, Integer parentId, String quadPath) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE semantic_chunks SET parent_id = ?, quad_path = ? WHERE chunk_key = ?")) {
            if (parentId == null) {
                ps.setNull(1, java.sql.Types.INTEGER);
            } else {
                ps.setInt(1, parentId);
            }
            ps.setString(2, quadPath);
            ps.setString(3, chunkKey);
            ps.executeUpdate();
        }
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
