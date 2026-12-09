package Model.DAO;

import Model.DTO.ChatSession;
import Utils.DBUtils;
import Utils.Like;
import Model.DAO.ChatMessageDAO;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class ChatSessionDAO {

    /**
     * Tạo 1 session mới, lưu vào database và trả về object ChatSession vừa tạo
     */
    public ChatSession createSession(String sessionName, int userId) {
        String sql = "INSERT INTO chat_sessions (session_name, user_id, is_pinned) VALUES (?, ?, 0)";
        ChatSession newSession = null;

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, sessionName);
            ps.setInt(2, userId);

            int affectedRows = ps.executeUpdate();

            if (affectedRows > 0) {
                // Lấy ID vừa được tự động sinh ra bởi IDENTITY(1,1)
                try ( ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) {
                        int generatedId = rs.getInt(1);

                        // Để có đầy đủ dữ liệu (bao gồm created_at do DB tự sinh), ta query lại (hoặc tự set)
                        // Ở đây query lại để đảm bảo đồng bộ hoàn toàn với SQL Server
                        newSession = getSessionById(generatedId, conn);
                        if (newSession != null) {
                            ChatMessageDAO chatMessageDAO = new ChatMessageDAO();
                            chatMessageDAO.createSystemMessage(chatMessageDAO.createInitMessage(userId), generatedId);
                        }
                    }
                }
            }
        } catch (Exception e) {
            throw new DataAccessException("ChatSessionDAO.createSession failed", e);
        }
        return newSession;
    }

    /**
     * Đổi tên session; chỉ khi session thuộc userId (Conv §2.3).
     */
    public boolean updateSessionNameForOwner(int sessionId, int userId, String newName) {
        String sql = "UPDATE chat_sessions SET session_name = ? WHERE session_id = ? AND user_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, newName);
            ps.setInt(2, sessionId);
            ps.setInt(3, userId);

            return ps.executeUpdate() == 1;
        } catch (Exception e) {
            throw new DataAccessException("ChatSessionDAO.updateSessionNameForOwner failed", e);
        }
    }

    /**
     * Cập nhật trạng thái pin của Session; chỉ khi session thuộc userId.
     */
    public boolean pinSessionForOwner(int sessionId, int userId, boolean pinned) {
        String sql = "UPDATE chat_sessions SET is_pinned = ? WHERE session_id = ? AND user_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setBoolean(1, pinned);
            ps.setInt(2, sessionId);
            ps.setInt(3, userId);

            return ps.executeUpdate() == 1;
        } catch (Exception e) {
            throw new DataAccessException("ChatSessionDAO.pinSessionForOwner failed", e);
        }
    }

    /**
     * Kiểm tra tính hợp lệ, xóa chat_messages trước rồi mới xóa chat_sessions
     */
    public boolean deleteSession(ChatSession session) {
        String checkSql = "SELECT session_name, user_id FROM chat_sessions WHERE session_id = ?";
        String deleteMessagesSql = "DELETE FROM chat_messages WHERE session_id = ?";
        String deleteSessionSql = "DELETE FROM chat_sessions WHERE session_id = ?";

        try ( Connection conn = DBUtils.getConnection()) {
            // Bước 1: Kiểm tra xem 2 session có giống nhau không (so sánh trong DB và Object truyền vào)
            boolean isMatch = false;
            try ( PreparedStatement psCheck = conn.prepareStatement(checkSql)) {
                psCheck.setInt(1, session.getSessionId());
                try ( ResultSet rs = psCheck.executeQuery()) {
                    if (rs.next()) {
                        String dbSessionName = rs.getString("session_name");
                        int dbUserId = rs.getInt("user_id");

                        if (dbSessionName.equals(session.getSessionName()) && dbUserId == session.getUserId()) {
                            isMatch = true;
                        }
                    }
                }
            }

            // Bước 2: Nếu khớp, tiến hành xóa (Sử dụng Transaction)
            if (isMatch) {
                try {
                    conn.setAutoCommit(false); // Bắt đầu Transaction

                    // Xóa các tin nhắn liên quan trước (khóa ngoại)
                    try ( PreparedStatement psMsg = conn.prepareStatement(deleteMessagesSql)) {
                        psMsg.setInt(1, session.getSessionId());
                        psMsg.executeUpdate();
                    }

                    // Xóa session
                    try ( PreparedStatement psSess = conn.prepareStatement(deleteSessionSql)) {
                        psSess.setInt(1, session.getSessionId());
                        psSess.executeUpdate();
                    }

                    conn.commit(); // Xác nhận Transaction
                    return true;

                } catch (SQLException ex) {
                    conn.rollback(); // Nếu có lỗi ở bất kỳ bước nào thì hoàn tác lại
                    throw ex;
                } finally {
                    conn.setAutoCommit(true); // Trả lại trạng thái mặc định
                }
            }
        } catch (Exception e) {
            throw new DataAccessException("ChatSessionDAO.deleteSession failed", e);
        }
        return false;
    }

    /**
     * Tìm session của userId theo tên (LIKE). Chỉ trả về session của chính user đó.
     */
    public List<ChatSession> findSessionByName(int userId, String sessionName) {
        List<ChatSession> list = new ArrayList<>();
        String sql = "SELECT * FROM chat_sessions WHERE user_id = ? AND session_name LIKE ? ESCAPE '\\'";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);
            // Thêm ký tự % để tìm kiếm chứa chuỗi (chứa từ khóa)
            ps.setString(2, Like.contains(sessionName));

            try ( ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(extractSessionFromResultSet(rs));
                }
            }
        } catch (Exception e) {
            throw new DataAccessException("ChatSessionDAO.findSessionByName failed", e);
        }
        return list;
    }

    /**
     * Lấy toàn bộ danh sách Chat Session của một user cụ thể, sắp xếp theo thời
     * gian tạo mới nhất (giảm dần)
     */
    public List<ChatSession> getAllSessionsByUserId(int userId) {
        List<ChatSession> list = new ArrayList<>();
        // NEW — pinned sessions float to the top, then sorted by newest:
        String sql = "SELECT * FROM chat_sessions WHERE user_id = ? ORDER BY is_pinned DESC, created_at DESC";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);

            try ( ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    // Tận dụng lại hàm helper extractSessionFromResultSet đã có
                    list.add(extractSessionFromResultSet(rs));
                }
            }
        } catch (Exception e) {
            throw new DataAccessException("ChatSessionDAO.getAllSessionsByUserId failed", e);
        }
        return list;
    }

    // ================== CÁC HÀM HỖ TRỢ (HELPER METHODS) ================== //
    /**
     * Hàm hỗ trợ lấy 1 Session bằng ID (Dùng trong lúc tạo mới session)
     */
    public ChatSession getSessionById(int sessionId, Connection conn) throws SQLException {
        String sql = "SELECT * FROM chat_sessions WHERE session_id = ?";
        try ( PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, sessionId);
            try ( ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return extractSessionFromResultSet(rs);
                }
            }
        }
        return null;
    }

    /**
     * Hàm lấy Session cho Controller sử dụng (Tự động quản lý Connection)
     */
    public ChatSession getSessionById(int sessionId) {
        try ( Connection conn = DBUtils.getConnection()) {
            return getSessionById(sessionId, conn);
        } catch (SQLException e) {
            throw new DataAccessException("ChatSessionDAO.getSessionById failed", e);
        }
    }

    /**
     * Hàm hỗ trợ map dữ liệu từ ResultSet sang Object ChatSession để tái sử
     * dụng code
     */
    private ChatSession extractSessionFromResultSet(ResultSet rs) throws SQLException {
        ChatSession session = new ChatSession();
        session.setSessionId(rs.getInt("session_id"));
        session.setSessionName(rs.getString("session_name"));
        session.setUserId(rs.getInt("user_id"));

        // Map DATETIME2 của SQL Server sang LocalDateTime của Java
        Timestamp timestamp = rs.getTimestamp("created_at");
        if (timestamp != null) {
            session.setCreatedAt(timestamp.toLocalDateTime());
        }

        session.setPinned(rs.getBoolean("is_pinned"));
        return session;
    }
}
