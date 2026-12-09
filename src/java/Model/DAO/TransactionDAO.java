package Model.DAO;

import Model.DTO.Transaction;
import Utils.DBUtils;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

public class TransactionDAO {

    /**
     * Tạo giao dịch mới — status mặc định là PENDING. started_at do DB tự set
     * (DEFAULT GETDATE()).
     */
    /**
     * Tạo giao dịch mới. Lấy status từ object truyền vào, nếu không có sẽ mặc
     * định là PENDING. started_at do DB tự set (DEFAULT GETDATE()).
     */
    public boolean createTransaction(Transaction t) {

        // FIX: Đổi 'PENDING' thành dấu chấm hỏi (?) để truyền giá trị động
        String sql
                = "INSERT INTO transactions(user_id, amount, type, status) "
                + "VALUES(?, ?, ?, ?)";

        Connection conn = null;

        try {
            conn = DBUtils.getConnection();

            PreparedStatement ps = conn.prepareStatement(sql);

            ps.setInt(1, t.getUserId());
            ps.setDouble(2, t.getAmount());
            ps.setString(3, t.getType());

            // FIX: Kiểm tra status từ Controller truyền xuống.
            // Nếu có (như lúc mua Premium truyền "SUCCESS") thì dùng luôn. 
            // Nếu null hoặc rỗng thì gán mặc định là "PENDING".
            String status = (t.getStatus() != null && !t.getStatus().trim().isEmpty())
                    ? t.getStatus()
                    : "PENDING";
            ps.setString(4, status);

            return ps.executeUpdate() > 0;

        } catch (SQLException e) {
            throw new DataAccessException("TransactionDAO.createTransaction failed", e);
        } finally {
            DBUtils.closeConnection(conn);
        }
    }

    public List<Transaction> getTransactionsByUserId(int userId) {

        List<Transaction> list = new ArrayList<>();

        String sql
                = "SELECT * FROM transactions "
                + "WHERE user_id = ? "
                + "ORDER BY started_at DESC";

        Connection conn = null;

        try {
            conn = DBUtils.getConnection();

            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setInt(1, userId);

            ResultSet rs = ps.executeQuery();

            while (rs.next()) {
                list.add(mapRow(rs));
            }

        } catch (SQLException e) {
            throw new DataAccessException("TransactionDAO.getTransactionsByUserId failed", e);
        } finally {
            DBUtils.closeConnection(conn);
        }

        return list;
    }

    /**
     * Lấy TẤT CẢ giao dịch (cho Admin). JOIN với bảng users để lấy username.
     */
    public List<Transaction> getTransactionsPage(int offset, int size) {

        List<Transaction> list = new ArrayList<>();

        String sql
                = "SELECT t.*, u.username "
                + "FROM transactions t "
                + "JOIN users u ON t.user_id = u.user_id "
                + "ORDER BY t.started_at DESC, t.transaction_id DESC "
                + "OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";

        try (Connection conn = DBUtils.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, offset);
            ps.setInt(2, size);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Transaction t = mapRow(rs);
                    t.setUsername(rs.getString("username"));
                    list.add(t);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("TransactionDAO.getTransactionsPage failed", e);
        }

        return list;
    }

    /**
     * Totals for the admin transaction cards, over ALL rows (not just the page on screen):
     * {count, sum of successful deposits, count of pending}.
     */
    public double[] getAdminStats() {
        String sql = "SELECT COUNT(*), "
                + "COALESCE(SUM(CASE WHEN t.status = 'SUCCESS' AND t.type = 'DEPOSIT' THEN t.amount ELSE 0 END), 0), "
                + "COALESCE(SUM(CASE WHEN t.status = 'PENDING' THEN 1 ELSE 0 END), 0) "
                + "FROM transactions t JOIN users u ON t.user_id = u.user_id";
        try (Connection conn = DBUtils.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {
            rs.next();
            return new double[]{rs.getLong(1), rs.getDouble(2), rs.getLong(3)};
        } catch (SQLException e) {
            throw new DataAccessException("TransactionDAO.getAdminStats failed", e);
        }
    }

    /**
     * Lấy 1 giao dịch theo ID.
     */
    public Transaction getTransactionById(int transactionId) {

        String sql = "SELECT * FROM transactions WHERE transaction_id = ?";

        Connection conn = null;

        try {
            conn = DBUtils.getConnection();

            PreparedStatement ps = conn.prepareStatement(sql);
            ps.setInt(1, transactionId);

            ResultSet rs = ps.executeQuery();

            if (rs.next()) {
                return mapRow(rs);
            }

        } catch (SQLException e) {
            throw new DataAccessException("TransactionDAO.getTransactionById failed", e);
        } finally {
            DBUtils.closeConnection(conn);
        }

        return null;
    }

    /** Như createTransaction nhưng dùng kết nối của service (cùng transaction); lỗi CSDL được ném ra để rollback. */
    public void insert(Connection conn, Transaction t) throws SQLException {
        String sql = "INSERT INTO transactions(user_id, amount, type, status) VALUES(?, ?, ?, ?)";
        try ( PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, t.getUserId());
            ps.setDouble(2, t.getAmount());
            ps.setString(3, t.getType());
            ps.setString(4, t.getStatus() != null && !t.getStatus().trim().isEmpty() ? t.getStatus() : "PENDING");
            if (ps.executeUpdate() != 1) {
                throw new SQLException("transaction insert affected no row");
            }
        }
    }

    /** Đọc một giao dịch trong transaction của service (sau UPDATE, dòng đã bị khóa bởi chính ta). */
    public Transaction getById(Connection conn, int transactionId) throws SQLException {
        try ( PreparedStatement ps = conn.prepareStatement("SELECT * FROM transactions WHERE transaction_id = ?")) {
            ps.setInt(1, transactionId);
            try ( ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRow(rs) : null;
            }
        }
    }

    /**
     * Chuyển trạng thái CÓ ĐIỀU KIỆN (Conv §8, F-21): chỉ khi giao dịch chưa hoàn tất (PENDING hoặc PROCESSING, D-12).
     * SUCCESS/CANCELLED ghi thêm completed_at.
     *
     * @return true nếu ĐÚNG người gọi này chuyển được; false nếu không tồn tại hoặc người khác đã xử lý xong
     */
    public boolean transitionStatus(Connection conn, int transactionId, String newStatus) throws SQLException {
        boolean finishing = "SUCCESS".equals(newStatus) || "CANCELLED".equals(newStatus);
        String sql = "UPDATE transactions SET status = ?" + (finishing ? ", completed_at = GETDATE()" : "")
                + " WHERE transaction_id = ? AND status IN ('PENDING', 'PROCESSING')";
        try ( PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newStatus);
            ps.setInt(2, transactionId);
            return ps.executeUpdate() == 1;
        }
    }

    /**
     * Helper: Map 1 row từ ResultSet sang Transaction object.
     */
    private Transaction mapRow(ResultSet rs) throws SQLException {

        Transaction t = new Transaction();

        t.setTransactionId(rs.getInt("transaction_id"));
        t.setUserId(rs.getInt("user_id"));
        t.setAmount(rs.getDouble("amount"));
        t.setType(rs.getString("type"));
        t.setStatus(rs.getString("status"));

        Timestamp startedTs = rs.getTimestamp("started_at");
        if (startedTs != null) {
            t.setStartedAt(startedTs.toLocalDateTime());
        }

        Timestamp completedTs = rs.getTimestamp("completed_at");
        if (completedTs != null) {
            t.setCompletedAt(completedTs.toLocalDateTime());
        }

        return t;
    }
}
