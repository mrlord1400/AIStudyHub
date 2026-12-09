/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package Model.DAO;

import Model.DTO.Tier;
import Model.DTO.User;
import Utils.DBUtils;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import Utils.PasswordUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

public class UserDAO {

    private static final Logger LOG = Logger.getLogger(UserDAO.class.getName());

    public boolean register(User user) {

        String sql
                = "INSERT INTO users(username,email,password_hash,role,tier_id,status) "
                + "VALUES(?,?,?,?,?,?)";

        Connection conn = null;

        try {
            conn = DBUtils.getConnection();

            PreparedStatement ps = conn.prepareStatement(sql);

            ps.setString(1, user.getUsername());
            ps.setString(2, user.getEmail());
            ps.setString(3, user.getPasswordHash());

            ps.setString(4, user.getRole());
            ps.setInt(5, user.getTierId());
            ps.setString(6, user.getStatus());

            return ps.executeUpdate() > 0;

        } catch (SQLException e) {
            // Hai lượt đăng ký cùng email cùng lúc: UNIQUE chặn lượt sau, trả "không đăng ký được" như khi pre-check thấy email đã có
            if (Utils.DbErrors.isDuplicateKey(e)) {
                return false;
            }
            throw new DataAccessException("UserDAO.register failed", e);
        } finally {
            DBUtils.closeConnection(conn);
        }
    }

    public User login(String email, String password) {

        // ONLY query by email. Do not include password in the WHERE clause!
        String sql = "SELECT * FROM users WHERE email = ?";
        Connection conn = null;

        try {
            conn = DBUtils.getConnection();
            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setString(1, email);

            ResultSet rs = ps.executeQuery();

            if (rs.next()) {
                // Get the hash stored in the database
                String dbPasswordHash = rs.getString("password_hash");

                // Verify the plain text password against the DB hash
                if (PasswordUtil.verifyPassword(password, dbPasswordHash)) {

                    User user = new User();
                    user.setUserId(rs.getInt("user_id"));
                    user.setUsername(rs.getString("username"));
                    user.setEmail(rs.getString("email"));
                    user.setPasswordHash(dbPasswordHash);
                    user.setRole(rs.getString("role"));
                    user.setTierId(rs.getInt("tier_id"));
                    user.setStatus(rs.getString("status"));

                    // --- MAP THÊM 2 CỘT QUẢN LÝ AI PROMPT ---
                    user.setAiPromptsToday(rs.getInt("ai_prompts_today"));
                    user.setLastPromptReset(rs.getTimestamp("last_prompt_reset"));

                    // Backwards-compatible DATETIME2 parsing
                    Timestamp expiresTs = rs.getTimestamp("expires_at");
                    if (expiresTs != null) {
                        user.setExpiresAt(expiresTs.toLocalDateTime());
                    }

                    Timestamp createdTs = rs.getTimestamp("created_at");
                    if (createdTs != null) {
                        user.setCreatedAt(createdTs.toLocalDateTime());
                    }

                    Timestamp updatedTs = rs.getTimestamp("updated_at");
                    if (updatedTs != null) {
                        user.setUpdatedAt(updatedTs.toLocalDateTime());
                    }

                    return user; // Successful login
                } else {
                    return null; // Passwords did not match (không log email: PII, F-40)
                }
            }

        } catch (SQLException e) {
            throw new DataAccessException("UserDAO.login failed", e);
        } finally {
            DBUtils.closeConnection(conn);
        }

        return null; // User not found or error occurred
    }

    /**
     * Cập nhật hồ sơ do ADMIN sửa: tên, email, vai trò, trạng thái. KHÔNG ghi số dư hay gói: đó là dữ liệu mà các luồng khác
     * (duyệt nạp, mua/gia hạn Premium) đổi song song, ghi lại giá trị đã đọc sẽ làm mất cập nhật của họ (F-20, T4.1).
     * Số dư đổi qua adjustBalance / setBalanceIfUnchanged, gói qua setTier.
     */
    public boolean updateUser(User user) {

        String sql
                = "UPDATE users "
                + "SET username = ?, email = ?, role = ?, status = ? "
                + "WHERE user_id = ?";

        Connection conn = null;

        try {

            conn = DBUtils.getConnection();

            PreparedStatement ps = conn.prepareStatement(sql);

            // Set the original fields
            ps.setString(1, user.getUsername());
            ps.setString(2, user.getEmail());

            // Set the new admin-editable fields
            ps.setString(3, user.getRole());
            ps.setString(4, user.getStatus());

            // Set the WHERE condition
            ps.setInt(5, user.getUserId());

            boolean updated = ps.executeUpdate() > 0;
            // Khóa/cấm: mọi thiết bị đã "ghi nhớ đăng nhập" mất hiệu lực (T3.4).
            if (updated && user.getStatus() != null && !"ACTIVE".equalsIgnoreCase(user.getStatus())) {
                new RememberTokenDAO().deleteAllForUser(user.getUserId());
            }
            return updated;

        } catch (SQLException e) {
            if (Utils.DbErrors.isDuplicateKey(e)) {
                return false;   // email của người khác (UNIQUE): không cập nhật được
            }
            throw new DataAccessException("UserDAO.updateUser failed", e);
        } finally {

            DBUtils.closeConnection(conn);
        }
    }

    /**
     * Người dùng tự sửa hồ sơ: chỉ tên và email của CHÍNH họ. Không ghi lại vai trò/trạng thái/số dư/gói đã đọc trước đó,
     * nên một lần lưu hồ sơ không thể hoàn tác việc admin khóa tài khoản, một khoản nạp hay một lần mua Premium vừa xảy ra.
     */
    public boolean updateProfile(int userId, String username, String email) {
        String sql = "UPDATE users SET username = ?, email = ? WHERE user_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, username);
            ps.setString(2, email);
            ps.setInt(3, userId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            if (Utils.DbErrors.isDuplicateKey(e)) {
                return false;   // email của người khác (UNIQUE): không cập nhật được
            }
            throw new DataAccessException("UserDAO.updateProfile failed", e);
        }
    }

    /**
     * Admin đặt số dư tuyệt đối, nhưng chỉ khi số dư vẫn đúng bằng giá trị admin vừa đọc (compare-and-set): nếu một khoản
     * nạp/mua đã đổi số dư giữa chừng thì KHÔNG ghi đè.
     *
     * @return true nếu đã đặt; false nếu user không còn hoặc số dư đã đổi
     */
    public boolean setBalanceIfUnchanged(int userId, int expectedBalance, int newBalance) {
        String sql = "UPDATE users SET balance = ? WHERE user_id = ? AND balance = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, newBalance);
            ps.setInt(2, userId);
            ps.setInt(3, expectedBalance);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new DataAccessException("setBalanceIfUnchanged failed userId=" + userId, e);
        }
    }

    /** Admin đổi gói (chỉ gọi khi giá trị khác hiện tại). */
    public boolean setTier(int userId, int tierId) {
        String sql = "UPDATE users SET tier_id = ? WHERE user_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, tierId);
            ps.setInt(2, userId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new DataAccessException("setTier failed userId=" + userId, e);
        }
    }

    /**
     * Cập nhật mật khẩu mới cho user theo email, dùng cho luồng Quên mật khẩu.
     * newPasswordHash phải là mật khẩu ĐÃ được hash bằng
     * PasswordUtil.hashPassword() trước khi truyền vào đây, để đồng bộ với cách
     * lưu mật khẩu lúc register.
     */
    public boolean updatePassword(String email, String newPasswordHash) {

        String sql = "UPDATE users SET password_hash = ? WHERE email = ?";

        Connection conn = null;

        try {
            conn = DBUtils.getConnection();

            PreparedStatement ps = conn.prepareStatement(sql);

            ps.setString(1, newPasswordHash);
            ps.setString(2, email);

            boolean updated = ps.executeUpdate() > 0;
            // Đổi/đặt lại mật khẩu: token ghi nhớ ở mọi thiết bị khác mất hiệu lực (T3.4).
            if (updated) {
                new RememberTokenDAO().deleteAllForEmail(email);
            }
            return updated;

        } catch (SQLException e) {
            throw new DataAccessException("UserDAO.updatePassword failed", e);
        } finally {
            DBUtils.closeConnection(conn);
        }
    }

    public User getUserById(int userId) {

        String sql = "SELECT * FROM users WHERE user_id = ?";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);

            ResultSet rs = ps.executeQuery();

            if (rs.next()) {
                User user = new User();
                user.setUserId(rs.getInt("user_id"));
                user.setUsername(rs.getString("username"));
                user.setEmail(rs.getString("email"));
                user.setPasswordHash(rs.getString("password_hash"));
                user.setRole(rs.getString("role"));
                user.setTierId(rs.getInt("tier_id"));
                user.setStatus(rs.getString("status"));
                user.setBalance(rs.getInt("balance"));

                // --- MAP THÊM 2 CỘT QUẢN LÝ AI PROMPT ---
                user.setAiPromptsToday(rs.getInt("ai_prompts_today"));
                user.setLastPromptReset(rs.getTimestamp("last_prompt_reset"));

                // Backwards-compatible DATETIME2 parsing
                Timestamp expiresTs = rs.getTimestamp("expires_at");
                if (expiresTs != null) {
                    user.setExpiresAt(expiresTs.toLocalDateTime());
                }

                Timestamp createdTs = rs.getTimestamp("created_at");
                if (createdTs != null) {
                    user.setCreatedAt(createdTs.toLocalDateTime());
                }

                Timestamp updatedTs = rs.getTimestamp("updated_at");
                if (updatedTs != null) {
                    user.setUpdatedAt(updatedTs.toLocalDateTime());
                }

                return user;
            }

        } catch (SQLException e) {
            throw new DataAccessException("UserDAO.getUserById failed", e);
        }

        return null;
    }

    public boolean deleteUserAndAssociatedData(int userId) {
        // 1. Khởi tạo các câu lệnh SQL theo thứ tự từ phụ thuộc thấp nhất lên cao nhất
        String updateAdminReportsSql = "UPDATE document_reports SET resolved_by_admin_id = NULL WHERE resolved_by_admin_id = ?";
        String deleteReporterReportsSql = "DELETE FROM document_reports WHERE reporter_id = ?";
        String deleteFriendshipsSql = "DELETE FROM friendships WHERE requester_id = ? OR addressee_id = ? OR blocker_id = ?";
        String deleteBookmarksSql = "DELETE FROM bookmarks WHERE user_id = ?";
        String deleteTransactionsSql = "DELETE FROM transactions WHERE user_id = ?";
        String deleteChatSessionsSql = "DELETE FROM chat_sessions WHERE user_id = ?";

        // Xóa documents (sẽ tự động cascade xóa document_extracted_text, document_reports và bookmarks của file này)
        String deleteDocumentsSql = "DELETE FROM documents WHERE user_id = ?";

        // Xóa thư mục từ LÁ lên gốc (self-referencing FK). Không đặt parent_folder_id = NULL hàng loạt như trước: "Tuần 1/Ghi chú"
        // và "Tuần 2/Ghi chú" sẽ cùng thành (user, NULL, "Ghi chú") và vi phạm UQ_folders_user_parent_name (T4.6).
        String deleteLeafFoldersSql = "DELETE FROM folders WHERE user_id = ? AND folder_id NOT IN "
                + "(SELECT parent_folder_id FROM folders WHERE parent_folder_id IS NOT NULL)";
        // Chu trình (A nằm dưới con cháu của chính nó, chưa bị chặn) không có lá: gỡ cha và đặt tên bằng id (duy nhất) rồi xóa
        String breakCyclesSql = "UPDATE folders SET parent_folder_id = NULL, folder_name = CAST(folder_id AS NVARCHAR(20)) WHERE user_id = ?";
        String deleteFoldersSql = "DELETE FROM folders WHERE user_id = ?";

        String deleteUserSql = "DELETE FROM users WHERE user_id = ?";

        try ( Connection conn = DBUtils.getConnection()) {
            // 2. Bắt đầu Transaction
            conn.setAutoCommit(false);

            try (
                     PreparedStatement psUpdateAdmin = conn.prepareStatement(updateAdminReportsSql);  PreparedStatement psDeleteReporter = conn.prepareStatement(deleteReporterReportsSql);  PreparedStatement psFriendships = conn.prepareStatement(deleteFriendshipsSql);  PreparedStatement psBookmarks = conn.prepareStatement(deleteBookmarksSql);  PreparedStatement psTransactions = conn.prepareStatement(deleteTransactionsSql);  PreparedStatement psChat = conn.prepareStatement(deleteChatSessionsSql);  PreparedStatement psDocs = conn.prepareStatement(deleteDocumentsSql);  PreparedStatement psLeafFolders = conn.prepareStatement(deleteLeafFoldersSql);  PreparedStatement psBreakCycles = conn.prepareStatement(breakCyclesSql);  PreparedStatement psFolders = conn.prepareStatement(deleteFoldersSql);  PreparedStatement psUser = conn.prepareStatement(deleteUserSql)) {
                // Bước A: Xử lý các Report (Gỡ tên Admin đã xử lý & xóa report do user này tạo)
                psUpdateAdmin.setInt(1, userId);
                psUpdateAdmin.executeUpdate();

                psDeleteReporter.setInt(1, userId);
                psDeleteReporter.executeUpdate();

                // Bước B: Xóa các mối quan hệ bạn bè (Bất kể là người gửi, người nhận hay người block)
                psFriendships.setInt(1, userId);
                psFriendships.setInt(2, userId);
                psFriendships.setInt(3, userId);
                psFriendships.executeUpdate();

                // Bước C: Xóa Bookmarks, Giao dịch (Transactions) và Lịch sử Chat (Session & Message)
                psBookmarks.setInt(1, userId);
                psBookmarks.executeUpdate();

                psTransactions.setInt(1, userId);
                psTransactions.executeUpdate();

                psChat.setInt(1, userId);
                psChat.executeUpdate();

                // Bước D: Xóa Tài liệu (Documents) - Phải làm trước Folder vì FK không có CASCADE
                psDocs.setInt(1, userId);
                psDocs.executeUpdate();

                // Bước E: Xóa Thư mục (Folders)
                psLeafFolders.setInt(1, userId);
                while (psLeafFolders.executeUpdate() > 0) {
                    // mỗi vòng gỡ một tầng lá; dừng khi không còn lá nào
                }
                psBreakCycles.setInt(1, userId);
                psBreakCycles.executeUpdate();   // chỉ còn dòng nếu có chu trình
                psFolders.setInt(1, userId);
                psFolders.executeUpdate();

                // Bước F: Cuối cùng, xóa User
                psUser.setInt(1, userId);
                int userDeleted = psUser.executeUpdate();

                // 3. Commit Transaction nếu mọi thứ thành công
                conn.commit();
                return userDeleted > 0;

            } catch (SQLException ex) {
                // 4. Rollback nếu có bất kỳ lỗi nào để bảo toàn dữ liệu
                conn.rollback();
                throw ex;
            } finally {
                // 5. Trả lại trạng thái auto-commit cho connection pool
                conn.setAutoCommit(true);
            }

        } catch (SQLException e) {
            throw new DataAccessException("UserDAO.deleteUserAndAssociatedData failed", e);
        }
    }

    public boolean checkPassword(int userId, String currentPassword) {

        String sql = "SELECT password_hash FROM users WHERE user_id = ?";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, userId);

            try ( ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String dbPasswordHash = rs.getString("password_hash");

                    return PasswordUtil.verifyPassword(
                            currentPassword,
                            dbPasswordHash);
                }
            }

        } catch (SQLException e) {
            throw new DataAccessException("UserDAO.checkPassword failed", e);
        }

        return false;
    }

    public User getUserByEmail(String email) {

        String sql
                = "SELECT * FROM users WHERE email = ?";

        try ( Connection conn
                = DBUtils.getConnection();  PreparedStatement ps
                = conn.prepareStatement(sql)) {

            ps.setString(1, email);

            ResultSet rs
                    = ps.executeQuery();

            if (rs.next()) {

                User user = new User();

                user.setUserId(
                        rs.getInt("user_id"));

                user.setUsername(
                        rs.getString("username"));

                user.setEmail(
                        rs.getString("email"));

                user.setPasswordHash(
                        rs.getString("password_hash"));

                user.setRole(
                        rs.getString("role"));

                user.setTierId(
                        rs.getInt("tier_id"));

                user.setStatus(
                        rs.getString("status"));
                user.setBalance(
                        rs.getInt("balance"));

                // --- MAP THÊM 2 CỘT QUẢN LÝ AI PROMPT ---
                user.setAiPromptsToday(rs.getInt("ai_prompts_today"));
                user.setLastPromptReset(rs.getTimestamp("last_prompt_reset"));

                return user;
            }

        } catch (Exception e) {
            throw new DataAccessException("UserDAO.getUserByEmail failed", e);
        }

        return null;
    }

    /**
     * Cộng/trừ số dư bằng MỘT câu lệnh có điều kiện (Conv §8, F-20): không đọc-sửa-ghi trong Java nên các lần gọi
     * song song không làm mất cập nhật, và số dư không bao giờ âm.
     *
     * @param conn kết nối của service đang giữ transaction (người gọi commit/rollback)
     * @return true khi đúng 1 dòng được cập nhật; false nếu user không tồn tại hoặc số dư sẽ âm
     * @throws SQLException khi CSDL lỗi (kể cả tràn số INT) để service rollback
     */
    public boolean adjustBalance(Connection conn, int userId, int delta) throws SQLException {
        String sql = "UPDATE users SET balance = balance + ? WHERE user_id = ? AND balance + ? >= 0";
        try ( PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, delta);
            ps.setInt(2, userId);
            ps.setInt(3, delta);
            return ps.executeUpdate() == 1;
        }
    }

    /** Như trên nhưng tự mở kết nối (một câu lệnh, tự commit). Lỗi CSDL -> DataAccessException. */
    public boolean adjustBalance(int userId, int delta) {
        try ( Connection conn = DBUtils.getConnection()) {
            return adjustBalance(conn, userId, delta);
        } catch (SQLException e) {
            throw new DataAccessException("adjustBalance failed userId=" + userId, e);
        }
    }

    /**
     * Giữ chỗ một lượt hỏi AI (F-24): tự reset bộ đếm nếu đã qua 24 giờ, rồi tăng 1 chỉ khi còn dưới giới hạn.
     * Hai câu lệnh có điều kiện, mỗi câu nguyên tử; không đọc-sửa-ghi trong Java.
     *
     * @return true nếu giữ được một lượt; false nếu đã hết lượt (người gọi trả 429)
     */
    public boolean tryConsumeAiPrompt(int userId, int limitPerDay) {
        String resetSql = "UPDATE users SET ai_prompts_today = 0, last_prompt_reset = GETDATE() "
                + "WHERE user_id = ? AND (last_prompt_reset IS NULL OR last_prompt_reset <= DATEADD(HOUR, -24, GETDATE()))";
        String takeSql = "UPDATE users SET ai_prompts_today = ai_prompts_today + 1 WHERE user_id = ? AND ai_prompts_today < ?";
        try ( Connection conn = DBUtils.getConnection()) {
            try ( PreparedStatement ps = conn.prepareStatement(resetSql)) {
                ps.setInt(1, userId);
                ps.executeUpdate();
            }
            try ( PreparedStatement ps = conn.prepareStatement(takeSql)) {
                ps.setInt(1, userId);
                ps.setInt(2, limitPerDay);
                return ps.executeUpdate() == 1;
            }
        } catch (SQLException e) {
            throw new DataAccessException("tryConsumeAiPrompt failed userId=" + userId, e);
        }
    }

    /**
     * Số phút còn lại tới lần reset lượt hỏi AI tiếp theo, tính bằng ĐỒNG HỒ CỦA CSDL (last_prompt_reset được ghi bằng GETDATE()),
     * nên không lệch nếu múi giờ của Tomcat khác SQL Server. 0 nếu không có mốc reset hoặc đã quá hạn.
     */
    public long minutesUntilAiReset(int userId) {
        String sql = "SELECT DATEDIFF(MINUTE, GETDATE(), DATEADD(DAY, 1, last_prompt_reset)) FROM users WHERE user_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try ( ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    long m = rs.getLong(1);
                    return rs.wasNull() ? 0 : Math.max(0, m);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("minutesUntilAiReset failed userId=" + userId, e);
        }
        return 0;
    }

    /** Trả lại một lượt hỏi AI khi Gemini lỗi (Q-3); không bao giờ xuống dưới 0. */
    public void refundAiPrompt(int userId) {
        String sql = "UPDATE users SET ai_prompts_today = ai_prompts_today - 1 WHERE user_id = ? AND ai_prompts_today > 0";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("refundAiPrompt failed userId=" + userId, e);
        }
    }

    /**
     * DEV ONLY: inserts a student and an admin account that share the given password.
     * The caller (AppStartupListener) only runs this when DEV_SEED_TEST_USERS=true, and takes the
     * password from config, so no credential lives in source.
     */
    public boolean seedTestUsers(String plainPassword) {
        String sql = "INSERT INTO users(username, email, password_hash, role, tier_id, status) VALUES(?,?,?,?,?,?)";
        String passwordHash = PasswordUtil.hashPassword(plainPassword);

        try (Connection conn = DBUtils.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {

            // --- Insert User 1: Student ---
            ps.setString(1, "student_user");
            ps.setString(2, "user@gmail.com");
            ps.setString(3, passwordHash);
            ps.setString(4, "STUDENT");
            ps.setInt(5, Tier.FREE);
            ps.setString(6, "ACTIVE");
            ps.addBatch();

            // --- Insert User 2: Admin ---
            ps.setString(1, "admin_user");
            ps.setString(2, "admin@gmail.com");
            ps.setString(3, passwordHash);
            ps.setString(4, "ADMIN");
            ps.setInt(5, Tier.PREMIUM);
            ps.setString(6, "ACTIVE");
            ps.addBatch();

            // Execute both inserts
            int[] results = ps.executeBatch();
            return results.length == 2;

        } catch (SQLException e) {
            LOG.log(Level.WARNING, "seedTestUsers failed (the users may already exist)", e);
        }

        return false;
    }

    public List<User> getAcceptedFriends(int myUserId) {

        List<User> friendList = new ArrayList<>();

        String sql = "SELECT u.* FROM users u "
                + "JOIN friendships f ON (u.user_id = f.requester_id OR u.user_id = f.addressee_id) "
                + "WHERE f.status = 'ACCEPTED' "
                + "AND (f.requester_id = ? OR f.addressee_id = ?) "
                + "AND u.user_id <> ?";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, myUserId);
            ps.setInt(2, myUserId);
            ps.setInt(3, myUserId); // Prevents the user from showing up in their own friend list

            ResultSet rs = ps.executeQuery();

            while (rs.next()) {
                User user = new User();
                user.setUserId(rs.getInt("user_id"));
                user.setUsername(rs.getString("username"));
                user.setEmail(rs.getString("email"));
                user.setPasswordHash(rs.getString("password_hash"));
                user.setRole(rs.getString("role"));
                user.setTierId(rs.getInt("tier_id"));
                user.setStatus(rs.getString("status"));
                user.setBalance(rs.getInt("balance"));

                // --- MAP THÊM 2 CỘT QUẢN LÝ AI PROMPT ---
                user.setAiPromptsToday(rs.getInt("ai_prompts_today"));
                user.setLastPromptReset(rs.getTimestamp("last_prompt_reset"));

                // Backwards-compatible DATETIME2 parsing
                Timestamp expiresTs = rs.getTimestamp("expires_at");
                if (expiresTs != null) {
                    user.setExpiresAt(expiresTs.toLocalDateTime());
                }

                Timestamp createdTs = rs.getTimestamp("created_at");
                if (createdTs != null) {
                    user.setCreatedAt(createdTs.toLocalDateTime());
                }

                Timestamp updatedTs = rs.getTimestamp("updated_at");
                if (updatedTs != null) {
                    user.setUpdatedAt(updatedTs.toLocalDateTime());
                }

                friendList.add(user);
            }

        } catch (SQLException e) {
            throw new DataAccessException("UserDAO.getAcceptedFriends failed", e);
        }

        return friendList;
    }

    public List<User> getPendingRequests(int myUserId) {

        List<User> pendingList = new ArrayList<>();

        String sql = "SELECT u.* FROM users u "
                + "JOIN friendships f ON u.user_id = f.requester_id "
                + "WHERE f.addressee_id = ? AND f.status = 'PENDING'";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, myUserId);

            ResultSet rs = ps.executeQuery();

            while (rs.next()) {
                User user = new User();
                user.setUserId(rs.getInt("user_id"));
                user.setUsername(rs.getString("username"));
                user.setEmail(rs.getString("email"));
                user.setPasswordHash(rs.getString("password_hash"));
                user.setRole(rs.getString("role"));
                user.setTierId(rs.getInt("tier_id"));
                user.setStatus(rs.getString("status"));
                user.setBalance(rs.getInt("balance"));

                // --- MAP THÊM 2 CỘT QUẢN LÝ AI PROMPT ---
                user.setAiPromptsToday(rs.getInt("ai_prompts_today"));
                user.setLastPromptReset(rs.getTimestamp("last_prompt_reset"));

                // Backwards-compatible DATETIME2 parsing
                Timestamp expiresTs = rs.getTimestamp("expires_at");
                if (expiresTs != null) {
                    user.setExpiresAt(expiresTs.toLocalDateTime());
                }

                Timestamp createdTs = rs.getTimestamp("created_at");
                if (createdTs != null) {
                    user.setCreatedAt(createdTs.toLocalDateTime());
                }

                Timestamp updatedTs = rs.getTimestamp("updated_at");
                if (updatedTs != null) {
                    user.setUpdatedAt(updatedTs.toLocalDateTime());
                }

                pendingList.add(user);
            }

        } catch (SQLException e) {
            throw new DataAccessException("UserDAO.getPendingRequests failed", e);
        }

        return pendingList;
    }

    public List<User> getBlockedUsers(int myUserId) {
        List<User> blockedList = new ArrayList<>();

        // Chỉ lấy friendship mà CHÍNH myUserId là người bấm nút Chặn (blocker_id)
        String sql = "SELECT u.* FROM users u "
                + "JOIN friendships f ON (u.user_id = f.requester_id OR u.user_id = f.addressee_id) "
                + "WHERE f.status = 'BLOCKED' "
                + "AND f.blocker_id = ? "
                + "AND u.user_id <> ?";

        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, myUserId);
            ps.setInt(2, myUserId);

            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                User user = new User();
                user.setUserId(rs.getInt("user_id"));
                user.setUsername(rs.getString("username"));
                user.setEmail(rs.getString("email"));
                user.setPasswordHash(rs.getString("password_hash"));
                user.setRole(rs.getString("role"));
                user.setTierId(rs.getInt("tier_id"));
                user.setStatus(rs.getString("status"));
                user.setBalance(rs.getInt("balance"));
                user.setAiPromptsToday(rs.getInt("ai_prompts_today"));
                user.setLastPromptReset(rs.getTimestamp("last_prompt_reset"));
                blockedList.add(user);
            }
        } catch (SQLException e) {
            throw new DataAccessException("UserDAO.getBlockedUsers failed", e);
        }
        return blockedList;
    }

    public List<User> getExpiredPremiumUsers() {
        List<User> list = new ArrayList<>();
        String sql = "SELECT * FROM users WHERE tier_id = " + Tier.PREMIUM + " AND expires_at IS NOT NULL AND expires_at <= GETDATE()";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql);  ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapExpiryUserRow(rs));
            }
        } catch (SQLException e) {
            throw new DataAccessException("UserDAO.getExpiredPremiumUsers failed", e);
        }
        return list;
    }

    public List<User> getPremiumUsersNeedingWarning(int hoursBeforeExpiry) {
        List<User> list = new ArrayList<>();
        String sql = "SELECT * FROM users WHERE tier_id = " + Tier.PREMIUM + " AND expires_at IS NOT NULL "
                + "AND expires_at <= DATEADD(HOUR, ?, GETDATE()) AND expires_at > GETDATE() "
                + "AND expiry_notified = 0";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, hoursBeforeExpiry);
            try ( ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapExpiryUserRow(rs));
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("UserDAO.getPremiumUsersNeedingWarning failed", e);
        }
        return list;
    }

    public boolean markExpiryNotified(int userId) {
        String sql = "UPDATE users SET expiry_notified = 1 WHERE user_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("UserDAO.markExpiryNotified failed", e);
        }
    }

    public boolean exists(Connection conn, int userId) throws SQLException {
        try ( PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM users WHERE user_id = ?")) {
            ps.setInt(1, userId);
            try ( ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /**
     * Mua Premium (F-22): chiếm gói bằng MỘT câu lệnh có điều kiện, nên hai lần bấm song song chỉ một lần thắng.
     * Từ chối khi đang là Premium còn hạn (hoặc Premium không có ngày hết hạn, vd. admin cấp tay): D-23.
     * Chạy trong transaction của PremiumService: nếu bước trừ tiền sau đó thất bại thì cả câu này được rollback.
     *
     * @return true nếu user vừa được nâng lên Premium 30 ngày; false nếu không tồn tại hoặc đã là Premium còn hạn
     */
    public boolean activatePremium(Connection conn, int userId, int days) throws SQLException {
        String sql = "UPDATE users SET tier_id = " + Tier.PREMIUM + ", expires_at = DATEADD(DAY, ?, GETDATE()), expiry_notified = 0 "
                + "WHERE user_id = ? AND NOT (ISNULL(tier_id, 0) = " + Tier.PREMIUM + " AND (expires_at IS NULL OR expires_at > GETDATE()))";
        try ( PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, days);
            ps.setInt(2, userId);
            return ps.executeUpdate() == 1;
        }
    }

    /**
     * Gia hạn Premium đã hết hạn (bộ lập lịch): chỉ khi user VẪN là Premium và ĐÃ đến hạn, nên hai lượt quét chồng nhau
     * hoặc một lần user tự mua trước đó không gia hạn/trừ tiền thêm lần nữa. Reset cờ cảnh báo cho chu kỳ mới.
     *
     * @return true nếu đúng lần gọi này gia hạn được
     */
    public boolean renewIfDue(Connection conn, int userId, int days) throws SQLException {
        String sql = "UPDATE users SET expires_at = DATEADD(DAY, ?, GETDATE()), expiry_notified = 0 "
                + "WHERE user_id = ? AND tier_id = " + Tier.PREMIUM + " AND expires_at IS NOT NULL AND expires_at <= GETDATE()";
        try ( PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, days);
            ps.setInt(2, userId);
            return ps.executeUpdate() == 1;
        }
    }

    /**
     * Hạ cấp về Free do không đủ tiền gia hạn, bật cờ để FE hiển thị banner lần sau.
     * Chỉ khi user vẫn là Premium đã đến hạn (không hạ cấp người vừa gia hạn/mua trong lúc bộ lập lịch đang chạy).
     *
     * @return true nếu đúng lần gọi này hạ cấp được
     */
    public boolean downgradeToFree(int userId) {
        String sql = "UPDATE users SET tier_id = " + Tier.FREE + ", expires_at = NULL, expiry_notified = 0, "
                + "downgrade_notice_pending = 1 "
                + "WHERE user_id = ? AND tier_id = " + Tier.PREMIUM + " AND expires_at IS NOT NULL AND expires_at <= GETDATE()";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            throw new DataAccessException("downgradeToFree failed userId=" + userId, e);
        }
    }

    /**
     * Gọi khi user login/mở dashboard để tắt banner sau khi đã hiển thị 1 lần
     */
    public boolean clearDowngradeNotice(int userId) {
        String sql = "UPDATE users SET downgrade_notice_pending = 0 WHERE user_id = ?";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, userId);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("UserDAO.clearDowngradeNotice failed", e);
        }
    }

    private User mapExpiryUserRow(ResultSet rs) throws SQLException {
        User user = new User();
        user.setUserId(rs.getInt("user_id"));
        user.setUsername(rs.getString("username"));
        user.setEmail(rs.getString("email"));
        user.setTierId(rs.getInt("tier_id"));
        user.setStatus(rs.getString("status"));
        user.setBalance(rs.getInt("balance"));
        Timestamp expiresTs = rs.getTimestamp("expires_at");
        if (expiresTs != null) {
            user.setExpiresAt(expiresTs.toLocalDateTime());
        }
        user.setExpiryNotified(rs.getBoolean("expiry_notified"));
        return user;
    }
}
