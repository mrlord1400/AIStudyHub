package Model.DAO;

import Model.DTO.User;
import Utils.DBUtils;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

public class AdminDAO {

    /** Number of accounts, for the dashboard card and the pager (COUNT, not a loaded list). */
    public long countUsers() {
        try (Connection conn = DBUtils.getConnection();
                PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM users");
                ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0;
        } catch (SQLException e) {
            throw new DataAccessException("AdminDAO.countUsers failed", e);
        }
    }

    /** One page of accounts in id order (the id is the total order, so pages never overlap). */
    public List<User> getUsersPage(int offset, int size) {

        List<User> users = new ArrayList<>();

        String sql = "SELECT * FROM users ORDER BY user_id ASC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";

        try (
                Connection conn = DBUtils.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)
        ) {
            ps.setInt(1, offset);
            ps.setInt(2, size);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    User user = new User();

                    user.setUserId(rs.getInt("user_id"));
                    user.setUsername(rs.getString("username"));
                    user.setEmail(rs.getString("email"));
                    user.setRole(rs.getString("role"));
                    user.setTierId(rs.getInt("tier_id"));
                    user.setStatus(rs.getString("status"));
                    user.setBalance(rs.getInt("balance"));

                    users.add(user);
                }
            }

        } catch (Exception e) {
            throw new DataAccessException("AdminDAO.getUsersPage failed", e);
        }

        return users;
    }

    public boolean createUser(User user) {

        String sql =
                "INSERT INTO users " +
                        "(username,email,password_hash,role,tier_id,status) " +
                        "VALUES(?,?,?,?,?,?)";

        try (
                Connection conn = DBUtils.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)
        ) {

            ps.setString(1, user.getUsername());
            ps.setString(2, user.getEmail());
            ps.setString(3, user.getPasswordHash());
            ps.setString(4, user.getRole());
            ps.setInt(5, user.getTierId());
            ps.setString(6, user.getStatus());

            return ps.executeUpdate() > 0;

        } catch (Exception e) {
            // Email đã tồn tại (UNIQUE): "không tạo được", như trước; controller báo create_failed
            if (e instanceof SQLException && Utils.DbErrors.isDuplicateKey((SQLException) e)) {
                return false;
            }
            throw new DataAccessException("AdminDAO.createUser failed", e);
        }
    }

    public boolean deleteUser(int userId) {

        Connection conn = null;

        try {

            conn = DBUtils.getConnection();
            conn.setAutoCommit(false);

            PreparedStatement ps1 =
                    conn.prepareStatement(
                            "DELETE FROM bookmarks WHERE user_id = ?");

            ps1.setInt(1, userId);
            ps1.executeUpdate();

            PreparedStatement ps2 =
                    conn.prepareStatement(
                            "DELETE FROM chat_sessions WHERE user_id = ?");

            ps2.setInt(1, userId);
            ps2.executeUpdate();

            PreparedStatement ps3 =
                    conn.prepareStatement(
                            "DELETE FROM documents WHERE user_id = ?");

            ps3.setInt(1, userId);
            ps3.executeUpdate();

            PreparedStatement ps4 =
                    conn.prepareStatement(
                            "DELETE FROM folders WHERE user_id = ?");

            ps4.setInt(1, userId);
            ps4.executeUpdate();

            PreparedStatement ps5 =
                    conn.prepareStatement(
                            "DELETE FROM users WHERE user_id = ?");

            ps5.setInt(1, userId);

            boolean success = ps5.executeUpdate() > 0;

            conn.commit();

            return success;

        } catch (Exception e) {

            try {
                if (conn != null) {
                    conn.rollback();
                }
            } catch (Exception ex) {
                e.addSuppressed(ex);
            }

            throw new DataAccessException("AdminDAO.deleteUser failed", e);

        } finally {

            DBUtils.closeConnection(conn);
        }
    }
}