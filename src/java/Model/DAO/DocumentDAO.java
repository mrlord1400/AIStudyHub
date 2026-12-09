package Model.DAO;

import Model.DTO.Document;
import Utils.DBUtils;
import Utils.Like;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

public class DocumentDAO {

    private static final Logger LOG = Logger.getLogger(DocumentDAO.class.getName());

    public int insertDocument(Document doc) {
        String sql = "INSERT INTO documents "
                + "(user_id, folder_id, title, file_extension, cloud_storage_url, file_size_mb, "
                + " ai_parsing_status, sharing_permission, share_link_token, is_flagged, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        try ( Connection conn = Utils.DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql, new String[]{"document_id"})) {

            ps.setInt(1, doc.getUserId());

            if (doc.getFolderId() != null) {
                ps.setInt(2, doc.getFolderId());
            } else {
                ps.setNull(2, java.sql.Types.INTEGER);
            }

            ps.setString(3, doc.getTitle());
            ps.setString(4, doc.getFileExtension());
            ps.setString(5, doc.getCloudStorageUrl());
            ps.setDouble(6, doc.getFileSizeMb());
            ps.setString(7, doc.getAiParsingStatus());
            ps.setString(8, doc.getSharingPermission());

            if (doc.getShareLinkToken() != null) {
                ps.setString(9, doc.getShareLinkToken());
            } else {
                ps.setNull(9, java.sql.Types.VARCHAR);
            }

            ps.setBoolean(10, doc.isFlagged());

            LocalDateTime now = LocalDateTime.now();
            ps.setTimestamp(11, java.sql.Timestamp.valueOf(
                    doc.getCreatedAt() != null ? doc.getCreatedAt() : now));
            ps.setTimestamp(12, java.sql.Timestamp.valueOf(
                    doc.getUpdatedAt() != null ? doc.getUpdatedAt() : now));

            int affectedRows = ps.executeUpdate();
            if (affectedRows == 0) {
                LOG.log(Level.WARNING, "insert document affected no rows userId={0}", doc.getUserId());
                return -1;
            }

            try ( ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    int docId = rs.getInt(1);
                    if (docId < 0) {
                        return docId;
                    } else {
                        doc.setDocumentId(docId);
                    }
                    return docId;
                }

            }

        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.insertDocument failed", e);
        }
        return -1;
    }

    /**
     * Chỉ cập nhật khi tài liệu thuộc userId (Conv §2.3).
     *
     * @return true khi đúng 1 dòng bị sửa; false nếu không tồn tại HOẶC không phải của userId
     */
    public boolean updateDocumentInfoForOwner(int documentId, int userId, String newTitle,
            Integer newFolderId, String newSharingPermission, String newCloudStorageUrl) {
        String sql = "UPDATE documents "
                + "SET title = ?, folder_id = ?, sharing_permission = ?, cloud_storage_url = ?, updated_at = ? "
                + "WHERE document_id = ? AND user_id = ?";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, newTitle);
            if (newFolderId != null) {
                ps.setInt(2, newFolderId);
            } else {
                ps.setNull(2, Types.INTEGER);
            }
            ps.setString(3, newSharingPermission);
            ps.setString(4, newCloudStorageUrl);
            ps.setTimestamp(5, java.sql.Timestamp.valueOf(LocalDateTime.now()));
            ps.setInt(6, documentId);
            ps.setInt(7, userId);

            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            if (Utils.DbErrors.isDuplicateKey(e)) {
                throw new DuplicateNameException("document title already exists in this folder", e);
            }
            throw new DataAccessException("DocumentDAO.updateDocumentInfoForOwner failed", e);
        }
    }

    public boolean updateSharingPermissionForOwner(int documentId, int userId, String newSharingPermission) {
        String sql = "UPDATE documents SET sharing_permission = ?, updated_at = ? WHERE document_id = ? AND user_id = ?";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newSharingPermission);
            ps.setTimestamp(2, java.sql.Timestamp.valueOf(LocalDateTime.now()));
            ps.setInt(3, documentId);
            ps.setInt(4, userId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.updateSharingPermissionForOwner failed", e);
        }
    }

    public boolean replaceDocumentFileForOwner(int docId, int userId, String newCloudUrl,
            double newFileSizeMb, String newFileExtension,
            String newTitle, Integer newFolderId, String newSharingPermission) {
        String sql = "UPDATE documents "
                + "SET cloud_storage_url = ?, file_size_mb = ?, file_extension = ?, "
                + "    title = ?, folder_id = ?, sharing_permission = ?, updated_at = ? "
                + "WHERE document_id = ? AND user_id = ?";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newCloudUrl);
            ps.setDouble(2, newFileSizeMb);
            ps.setString(3, newFileExtension);
            ps.setString(4, newTitle);

            if (newFolderId != null) {
                ps.setInt(5, newFolderId);
            } else {
                ps.setNull(5, Types.INTEGER);
            }

            ps.setString(6, newSharingPermission);
            ps.setTimestamp(7, java.sql.Timestamp.valueOf(LocalDateTime.now()));
            ps.setInt(8, docId);
            ps.setInt(9, userId);
            return ps.executeUpdate() == 1;

        } catch (SQLException e) {
            if (Utils.DbErrors.isDuplicateKey(e)) {
                throw new DuplicateNameException("document title already exists in this folder", e);
            }
            throw new DataAccessException("DocumentDAO.replaceDocumentFileForOwner failed", e);
        }
    }

    /**
     * Chỉ xóa khi tài liệu thuộc userId. Admin xóa qua deleteDocumentAndDependencies.
     * Bookmarks / extracted text / reports tự xóa theo ON DELETE CASCADE.
     */
    public boolean deleteDocumentForOwner(int documentId, int userId) {
        String sql = "DELETE FROM documents WHERE document_id = ? AND user_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, documentId);
            ps.setInt(2, userId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.deleteDocumentForOwner failed", e);
        }
    }

    public Document findById(int documentId) {
        String sql = "SELECT * FROM documents WHERE document_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, documentId);
            try ( ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.findById failed", e);
        }
        return null;
    }

    private Document mapRow(ResultSet rs) throws SQLException {
        Document doc = new Document();
        doc.setDocumentId(rs.getInt("document_id"));
        doc.setUserId(rs.getInt("user_id"));

        int folderId = rs.getInt("folder_id");
        doc.setFolderId(rs.wasNull() ? null : folderId);

        doc.setTitle(rs.getString("title"));
        doc.setFileExtension(rs.getString("file_extension"));
        doc.setCloudStorageUrl(rs.getString("cloud_storage_url"));
        doc.setFileSizeMb(rs.getDouble("file_size_mb"));
        doc.setAiParsingStatus(rs.getString("ai_parsing_status"));
        doc.setSharingPermission(rs.getString("sharing_permission"));
        doc.setShareLinkToken(rs.getString("share_link_token"));
        doc.setFlagged(rs.getBoolean("is_flagged"));

        // Các cột tuỳ chọn: không phải câu SELECT nào cũng có, nên thiếu cột không phải lỗi
        try {
            doc.setBookmarkCount(rs.getInt("bookmark_count"));
        } catch (SQLException ignored) {
            // cột không có trong kết quả
        }
        try {
            doc.setDownloadCount(rs.getInt("download_count"));
        } catch (SQLException ignored) {
            // cột không có trong kết quả
        }
        try {
            doc.setTotalReportScore(rs.getDouble("total_report_score"));
        } catch (SQLException ignored) {
            // cột không có trong kết quả
        }

        Timestamp ts = rs.getTimestamp("created_at");
        if (ts != null) {
            doc.setCreatedAt(ts.toLocalDateTime());
        }

        Timestamp tsUpdate = rs.getTimestamp("updated_at");
        if (tsUpdate != null) {
            doc.setUpdatedAt(tsUpdate.toLocalDateTime());
        }

        return doc;
    }

    public java.util.List<Document> getDocumentsByUserId(int userId) {
        java.util.List<Document> list = new java.util.ArrayList<>();
        String sql = "SELECT * FROM documents WHERE user_id = ? ORDER BY created_at DESC";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try ( ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.getDocumentsByUserId failed", e);
        }
        return list;
    }

    public java.util.List<Document> getDocumentsByFolder(int userId, Integer folderId) {
        java.util.List<Document> list = new java.util.ArrayList<>();
        String sql;
        if (folderId == null) {
            sql = "SELECT * FROM documents WHERE user_id = ? AND folder_id IS NULL ORDER BY created_at DESC";
        } else {
            sql = "SELECT * FROM documents WHERE user_id = ? AND folder_id = ? ORDER BY created_at DESC";
        }

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            if (folderId != null) {
                ps.setInt(2, folderId);
            }
            try ( ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.getDocumentsByFolder failed", e);
        }
        return list;
    }

    public java.util.List<Document> getDocumentsByFolderId(int folderId) {
        java.util.List<Document> list = new java.util.ArrayList<>();
        String sql = "SELECT * FROM documents WHERE folder_id = ?";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, folderId);
            try ( ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.getDocumentsByFolderId failed", e);
        }
        return list;
    }

    public int deleteDocumentsByFolderId(int folderId) {
        String sql = "DELETE FROM documents WHERE folder_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, folderId);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.deleteDocumentsByFolderId failed", e);
        }
    }

    public Document findDuplicateByTitle(int userId, String title, Integer folderId) {
        String sql;
        if (folderId == null) {
            sql = "SELECT * FROM documents WHERE user_id = ? AND title = ? AND folder_id IS NULL";
        } else {
            sql = "SELECT * FROM documents WHERE user_id = ? AND title = ? AND folder_id = ?";
        }

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setString(2, title);
            if (folderId != null) {
                ps.setInt(3, folderId);
            }
            try ( ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.findDuplicateByTitle failed", e);
        }
        return null;
    }

    public boolean titleExistsAtLocation(int userId, String title, Integer folderId, int excludeDocId) {
        String sql;
        if (folderId == null) {
            sql = "SELECT COUNT(*) FROM documents WHERE user_id = ? AND title = ? AND folder_id IS NULL AND document_id != ?";
        } else {
            sql = "SELECT COUNT(*) FROM documents WHERE user_id = ? AND title = ? AND folder_id = ? AND document_id != ?";
        }

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setString(2, title);
            if (folderId == null) {
                ps.setInt(3, excludeDocId);
            } else {
                ps.setInt(3, folderId);
                ps.setInt(4, excludeDocId);
            }
            try ( ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1) > 0;
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.titleExistsAtLocation failed", e);
        }
        return false;
    }

    public Document findByTitleAndUserId(int userId, String title) {
        String sql = "SELECT * FROM documents WHERE user_id = ? AND title = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setString(2, title);
            try ( ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.findByTitleAndUserId failed", e);
        }

        String sqlLike = "SELECT TOP 1 * FROM documents WHERE user_id = ? AND title LIKE ? ESCAPE '\\'";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sqlLike)) {
            ps.setInt(1, userId);
            ps.setString(2, Like.contains(title));
            try ( ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapRow(rs);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.findByTitleAndUserId failed", e);
        }
        return null;
    }

    public boolean updateAiParsingStatus(int documentId, String status) {
        String sql = "UPDATE documents SET ai_parsing_status = ? WHERE document_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setInt(2, documentId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.updateAiParsingStatus failed", e);
        }
    }

    public boolean incrementDownloadCount(int documentId) {
        String sql = "UPDATE documents SET download_count = download_count + 1 WHERE document_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, documentId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.incrementDownloadCount failed", e);
        }
    }

    // 🔥 HÀM ĐÃ SỬA: TÍCH HỢP TÌM KIẾM VÀ SẮP XẾP TỪ BACKEND
    // FIX (bug tài liệu flagged bị mất): không loại bỏ hoàn toàn tài liệu is_flagged=1
    // khỏi kết quả nữa, chỉ ẩn với người khác — chính chủ sở hữu vẫn thấy được để sửa report của mình.
    /**
     * Số tài liệu mà {@link #getExploreDocuments} sẽ trả về cho cùng điều kiện (dùng để chia trang, T6.3).
     * Cùng điều kiện lọc: PUBLIC hoặc FRIENDS_ONLY của bạn bè, ẩn tài liệu bị cắm cờ (trừ của chính mình), từ khóa.
     */
    public long countExploreDocuments(int currentUserId, boolean isFriendsView, String searchQuery) {
        boolean hasSearch = searchQuery != null && !searchQuery.trim().isEmpty();
        String searchCondition = hasSearch ? " AND (d.title LIKE ? ESCAPE '\\' OR u.username LIKE ? ESCAPE '\\') " : "";
        String sql;
        if (isFriendsView) {
            sql = "SELECT COUNT(*) FROM documents d "
                    + "INNER JOIN users u ON d.user_id = u.user_id "
                    + "INNER JOIN friendships f ON (d.user_id = f.addressee_id OR d.user_id = f.requester_id) "
                    + "WHERE d.sharing_permission = 'FRIENDS_ONLY' AND (d.is_flagged = 0 OR d.user_id = ?) "
                    + "AND (f.requester_id = ? OR f.addressee_id = ?) AND d.user_id != ? "
                    + "AND f.status = 'ACCEPTED' "
                    + searchCondition;
        } else {
            sql = "SELECT COUNT(*) FROM documents d "
                    + "INNER JOIN users u ON d.user_id = u.user_id "
                    + "WHERE d.sharing_permission = 'PUBLIC' AND (d.is_flagged = 0 OR d.user_id = ?) "
                    + searchCondition;
        }
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            int i = 1;
            ps.setInt(i++, currentUserId);
            if (isFriendsView) {
                ps.setInt(i++, currentUserId);
                ps.setInt(i++, currentUserId);
                ps.setInt(i++, currentUserId);
            }
            if (hasSearch) {
                String like = Like.contains(searchQuery);
                ps.setString(i++, like);
                ps.setString(i++, like);
            }
            try ( ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.countExploreDocuments failed", e);
        }
    }

    // FIX (sort không hoạt động): gắn biến orderBy (đã ưu tiên is_flagged ASC xuống cuối)
    // vào câu SQL thật, trước đây orderBy được tính nhưng không dùng.
    public List<Document> getExploreDocuments(int currentUserId, boolean isFriendsView, String searchQuery, String sortBy,
            int offset, int size) {
        List<Document> list = new ArrayList<>();
        String sql;

        // Xử lý điều kiện tìm kiếm (Tên file hoặc Tên người đăng)
        String searchCondition = "";
        if (searchQuery != null && !searchQuery.trim().isEmpty()) {
            searchCondition = " AND (d.title LIKE ? ESCAPE '\\' OR u.username LIKE ? ESCAPE '\\') ";
        }

        // Xử lý tiêu chí sắp xếp ưu tiên
        // NGUYÊN TẮC: is_flagged ASC (bình thường lên đầu, cắm cờ xuống chót) -> is_bookmarked DESC (đã lưu lên đầu) -> sortBy DESC
        String orderBy;
        if ("downloads".equals(sortBy)) {
            orderBy = " ORDER BY d.is_flagged ASC, is_bookmarked DESC, ISNULL(d.download_count, 0) DESC, d.document_id DESC";
        } else if ("bookmarks".equals(sortBy)) {
            orderBy = " ORDER BY d.is_flagged ASC, is_bookmarked DESC, ISNULL(d.bookmark_count, 0) DESC, d.document_id DESC";
        } else {
            // Default "date"
            orderBy = " ORDER BY d.is_flagged ASC, is_bookmarked DESC, COALESCE(d.updated_at, d.created_at) DESC, d.document_id DESC";
        }

        if (isFriendsView) {
            sql = "SELECT d.*, u.username AS author_username, "
                    + "CASE WHEN b.bookmark_id IS NOT NULL THEN 1 ELSE 0 END AS is_bookmarked "
                    + "FROM documents d "
                    + "INNER JOIN users u ON d.user_id = u.user_id "
                    + "INNER JOIN friendships f ON (d.user_id = f.addressee_id OR d.user_id = f.requester_id) "
                    + "LEFT JOIN bookmarks b ON d.document_id = b.document_id AND b.user_id = ? "
                    + "WHERE d.sharing_permission = 'FRIENDS_ONLY' AND (d.is_flagged = 0 OR d.user_id = ?) "
                    + "AND (f.requester_id = ? OR f.addressee_id = ?) AND d.user_id != ? "
                    + "AND f.status = 'ACCEPTED' "
                    + searchCondition
                    + orderBy
                    + " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        } else {
            sql = "SELECT d.*, u.username AS author_username, "
                    + "CASE WHEN b.bookmark_id IS NOT NULL THEN 1 ELSE 0 END AS is_bookmarked "
                    + "FROM documents d "
                    + "INNER JOIN users u ON d.user_id = u.user_id "
                    + "LEFT JOIN bookmarks b ON d.document_id = b.document_id AND b.user_id = ? "
                    + "WHERE d.sharing_permission = 'PUBLIC' AND (d.is_flagged = 0 OR d.user_id = ?) "
                    + searchCondition
                    + orderBy
                    + " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        }

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            int paramIndex = 1;

            // param cho LEFT JOIN bookmarks b.user_id = ?
            ps.setInt(paramIndex++, currentUserId);
            // param cho (d.is_flagged = 0 OR d.user_id = ?) -- để chính chủ vẫn thấy tài liệu bị cấm cờ của mình
            ps.setInt(paramIndex++, currentUserId);

            if (isFriendsView) {
                ps.setInt(paramIndex++, currentUserId); // f.requester_id = ?
                ps.setInt(paramIndex++, currentUserId); // f.addressee_id = ?
                ps.setInt(paramIndex++, currentUserId); // d.user_id != ?
            }

            if (searchQuery != null && !searchQuery.trim().isEmpty()) {
                String likeParam = Like.contains(searchQuery);
                ps.setString(paramIndex++, likeParam); // cho d.title
                ps.setString(paramIndex++, likeParam); // cho u.username
            }
            ps.setInt(paramIndex++, offset);
            ps.setInt(paramIndex++, size);

            try ( ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Document doc = mapRow(rs);
                    try {
                        doc.setAuthorUsername(rs.getString("author_username"));
                    } catch (SQLException ignored) {
                        // cột tuỳ chọn, không có trong mọi câu SELECT
                    }

                    try {
                        doc.setIsBookmarked(rs.getInt("is_bookmarked") == 1);
                    } catch (SQLException ignored) {
                        // cột tuỳ chọn, không có trong mọi câu SELECT
                    }

                    list.add(doc);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.getExploreDocuments failed", e);
        }
        return list;
    }

    public int[] getExploreStats(int currentUserId, boolean isFriendsView) {
        int[] stats = new int[3];
        String sql;

        if (isFriendsView) {
            sql = "SELECT COUNT(d.document_id) as total_docs, "
                    + "COUNT(DISTINCT d.user_id) as total_contributors, "
                    + "ISNULL(SUM(d.download_count), 0) as total_downloads "
                    + "FROM documents d "
                    + "INNER JOIN friendships f ON (d.user_id = f.addressee_id OR d.user_id = f.requester_id) "
                    + "WHERE d.sharing_permission = 'FRIENDS_ONLY' AND d.is_flagged = 0 "
                    + "AND (f.requester_id = ? OR f.addressee_id = ?) AND d.user_id != ? "
                    + "AND f.status = 'ACCEPTED'";
        } else {
            sql = "SELECT COUNT(document_id) as total_docs, "
                    + "COUNT(DISTINCT user_id) as total_contributors, "
                    + "ISNULL(SUM(download_count), 0) as total_downloads "
                    + "FROM documents WHERE sharing_permission = 'PUBLIC' AND is_flagged = 0";
        }

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            if (isFriendsView) {
                ps.setInt(1, currentUserId);
                ps.setInt(2, currentUserId);
                ps.setInt(3, currentUserId);
            }
            try ( ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    stats[0] = rs.getInt("total_docs");
                    stats[1] = rs.getInt("total_contributors");
                    stats[2] = rs.getInt("total_downloads");
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.getExploreStats failed", e);
        }
        return stats;
    }

    // ─── THAO TÁC TOGGLE BOOKMARK ──────────────────────────────────────────
    public boolean toggleBookmark(int userId, int documentId) {
        boolean isNowBookmarked = false;
        String checkSql = "SELECT bookmark_id FROM bookmarks WHERE user_id = ? AND document_id = ?";
        boolean exists = false;

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(checkSql)) {
            ps.setInt(1, userId);
            ps.setInt(2, documentId);
            try ( ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    exists = true;
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.toggleBookmark failed", e);
        }

        try ( Connection conn = DBUtils.getConnection()) {
            if (exists) {
                String delSql = "DELETE FROM bookmarks WHERE user_id = ? AND document_id = ?";
                try ( PreparedStatement ps = conn.prepareStatement(delSql)) {
                    ps.setInt(1, userId);
                    ps.setInt(2, documentId);
                    ps.executeUpdate();
                }
                updateDocumentBookmarkCount(conn, documentId, -1);
                isNowBookmarked = false;
            } else {
                String insSql = "INSERT INTO bookmarks (user_id, document_id) VALUES (?, ?)";
                try ( PreparedStatement ps = conn.prepareStatement(insSql)) {
                    ps.setInt(1, userId);
                    ps.setInt(2, documentId);
                    ps.executeUpdate();
                    updateDocumentBookmarkCount(conn, documentId, 1);
                } catch (SQLException dup) {
                    // Hai lần bấm gần như cùng lúc: yêu cầu kia đã thêm bookmark này (UQ_user_document), trạng thái đã đúng
                    if (!Utils.DbErrors.isDuplicateKey(dup)) {
                        throw dup;
                    }
                }
                isNowBookmarked = true;
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.toggleBookmark failed", e);
        }

        return isNowBookmarked;
    }

    private void updateDocumentBookmarkCount(Connection conn, int documentId, int change) throws SQLException {
        String sql = "UPDATE documents SET bookmark_count = bookmark_count + ? WHERE document_id = ?";
        try ( PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, change);
            ps.setInt(2, documentId);
            ps.executeUpdate();
        }
    }

    public int getBookmarkCount(int documentId) {
        String sql = "SELECT bookmark_count FROM documents WHERE document_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, documentId);
            try ( ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.getBookmarkCount failed", e);
        }
        return 0;
    }

    /**
     * Cộng (delta &gt; 0) hoặc trừ (delta &lt; 0) điểm báo cáo của tài liệu ngay trong SQL (T4.7, F-75): không đọc-sửa-ghi
     * trong Java, nên 10 người báo cáo cùng lúc cộng đúng tổng điểm. Điểm luôn nằm trong [0, 999.99] (cột DECIMAL(5,2)).
     * Câu lệnh này cũng KHÓA dòng tài liệu cho tới hết transaction, nên các thao tác báo cáo trên cùng một tài liệu xếp hàng.
     * Cờ không đổi ở đây: gọi {@link #recomputeFlag} sau khi dòng báo cáo đã được thêm/sửa/xóa.
     *
     * @return true nếu tài liệu tồn tại
     */
    public boolean applyReportScoreDelta(Connection conn, int documentId, double delta) throws SQLException {
        String sql = "UPDATE documents SET total_report_score = "
                + "(CASE WHEN ISNULL(total_report_score, 0) + ? < 0 THEN 0 WHEN ISNULL(total_report_score, 0) + ? > 999.99 THEN 999.99 "
                + "ELSE ISNULL(total_report_score, 0) + ? END), updated_at = ? WHERE document_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setDouble(1, delta);
            ps.setDouble(2, delta);
            ps.setDouble(3, delta);
            ps.setTimestamp(4, java.sql.Timestamp.valueOf(LocalDateTime.now()));
            ps.setInt(5, documentId);
            return ps.executeUpdate() == 1;
        }
    }

    /**
     * Tính lại cờ từ các báo cáo CÒN LẠI (D-26): cắm cờ khi điểm &gt; 0 và còn ít nhất một báo cáo mà ngưỡng tự cắm cờ của lý do
     * của nó &lt;= điểm hiện tại. Xóa/sửa một báo cáo nhẹ vì thế không gỡ cờ mà báo cáo nặng hơn vẫn đủ để giữ.
     */
    public void recomputeFlag(Connection conn, int documentId) throws SQLException {
        String sql = "UPDATE documents SET is_flagged = CASE WHEN total_report_score > 0 AND EXISTS ("
                + "SELECT 1 FROM document_reports r JOIN report_reason_configs c ON c.reason_code = r.reason_code "
                + "WHERE r.document_id = documents.document_id AND c.auto_flag_threshold <= documents.total_report_score) THEN 1 ELSE 0 END "
                + "WHERE document_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, documentId);
            ps.executeUpdate();
        }
    }

    public long countPublicDocumentsForAdmin() {
        String sql = "SELECT COUNT(*) FROM documents d INNER JOIN users u ON d.user_id = u.user_id WHERE d.sharing_permission = 'PUBLIC'";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql);  ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0;
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.countPublicDocumentsForAdmin failed", e);
        }
    }

    /** Một trang tài liệu công khai cho admin: bị cắm cờ trước, điểm báo cáo cao trước, id làm khóa phụ (T6.3). */
    public List<Document> getPublicDocumentsForAdmin(int offset, int size) {
        List<Document> list = new ArrayList<>();
        String sql = "SELECT d.*, u.username AS author_username "
                + "FROM documents d "
                + "INNER JOIN users u ON d.user_id = u.user_id "
                + "WHERE d.sharing_permission = 'PUBLIC' "
                + "ORDER BY d.is_flagged DESC, d.total_report_score DESC, d.document_id DESC "
                + "OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, offset);
            ps.setInt(2, size);
            try ( ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Document doc = mapRow(rs);
                    try {
                        doc.setAuthorUsername(rs.getString("author_username"));
                    } catch (SQLException ignored) {
                        // cột tuỳ chọn, không có trong mọi câu SELECT
                    }
                    list.add(doc);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.getPublicDocumentsForAdmin failed", e);
        }
        return list;
    }

    public boolean deleteDocumentAndDependencies(int documentId) {
        boolean isSuccess = false;
        Connection conn = null;
        PreparedStatement psDeleteReports = null;
        PreparedStatement psDeleteBookmarks = null;
        PreparedStatement psDeleteExtractedText = null;
        PreparedStatement psDeleteDoc = null;

        try {
            conn = DBUtils.getConnection();
            conn.setAutoCommit(false);

            // 1. Dọn dẹp Document Reports
            String sqlReports = "DELETE FROM document_reports WHERE document_id = ?";
            psDeleteReports = conn.prepareStatement(sqlReports);
            psDeleteReports.setInt(1, documentId);
            psDeleteReports.executeUpdate();

            // 2. Dọn dẹp Bookmarks
            String sqlBookmarks = "DELETE FROM bookmarks WHERE document_id = ?";
            psDeleteBookmarks = conn.prepareStatement(sqlBookmarks);
            psDeleteBookmarks.setInt(1, documentId);
            psDeleteBookmarks.executeUpdate();

            // 3. Dọn dẹp Text đã trích xuất
            String sqlExtract = "DELETE FROM document_extracted_text WHERE document_id = ?";
            psDeleteExtractedText = conn.prepareStatement(sqlExtract);
            psDeleteExtractedText.setInt(1, documentId);
            psDeleteExtractedText.executeUpdate();

            // 4. Xử lí Document
            String sqlDoc = "DELETE FROM documents WHERE document_id = ?";
            psDeleteDoc = conn.prepareStatement(sqlDoc);
            psDeleteDoc.setInt(1, documentId);
            int rowsAffected = psDeleteDoc.executeUpdate();

            conn.commit(); // Chốt giao dịch
            isSuccess = (rowsAffected > 0);

        } catch (SQLException e) {
            if (conn != null) {
                try {
                    conn.rollback();
                } catch (SQLException ex) {
                    e.addSuppressed(ex);
                }
            }
            throw new DataAccessException("DocumentDAO.deleteDocumentAndDependencies failed", e);
        } finally {
            try {
                if (psDeleteReports != null) {
                    psDeleteReports.close();
                }
                if (psDeleteBookmarks != null) {
                    psDeleteBookmarks.close();
                }
                if (psDeleteExtractedText != null) {
                    psDeleteExtractedText.close();
                }
                if (psDeleteDoc != null) {
                    psDeleteDoc.close();
                }
                if (conn != null) {
                    conn.setAutoCommit(true);
                    conn.close();
                }
            } catch (SQLException e) {
                // Đóng tài nguyên thất bại không được che lỗi gốc đang bay lên, và không làm hỏng kết quả đã commit
                LOG.log(Level.WARNING, "closing resources failed after deleting a document", e);
            }
        }
        return isSuccess;
    }

    public double getTotalStorageUsed(int userId) {
        String sql = "SELECT SUM(file_size_mb) FROM documents WHERE user_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try ( ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getDouble(1); // Trả về tổng số MB
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.getTotalStorageUsed failed", e);
        }
        return 0.0;
    }

    public List<Document> searchDocumentsByUserId(int userId, String keyword) {
        List<Document> list = new ArrayList<>();
        String sql = "SELECT * FROM documents WHERE user_id = ? AND title LIKE ? ESCAPE '\\' ORDER BY created_at DESC";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setString(2, Like.contains(keyword));
            try ( ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.searchDocumentsByUserId failed", e);
        }
        return list;
    }

    /**
     * 🔥 MỚI: Dùng khi Admin chuyển trạng thái một user sang SUSPENDED.
     * Tự động đẩy toàn bộ tài liệu đang ở chế độ PUBLIC của user đó về PRIVATE,
     * để tuân thủ quy định "user bị suspend không được công khai tài liệu".
     * Tài liệu FRIENDS_ONLY hoặc PRIVATE không bị ảnh hưởng.
     */
    public boolean privatizePublicDocumentsByUserId(int userId) {
        String sql = "UPDATE documents SET sharing_permission = 'PRIVATE', updated_at = ? "
                + "WHERE user_id = ? AND sharing_permission = 'PUBLIC'";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setTimestamp(1, java.sql.Timestamp.valueOf(LocalDateTime.now()));
            ps.setInt(2, userId);
            ps.executeUpdate();
            // Không cần rowCount > 0 vì user có thể không có tài liệu PUBLIC nào -> vẫn coi là thành công
            return true;
        } catch (SQLException e) {
            throw new DataAccessException("DocumentDAO.privatizePublicDocumentsByUserId failed", e);
        }
    }
}