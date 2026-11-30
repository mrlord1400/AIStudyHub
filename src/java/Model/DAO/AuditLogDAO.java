package Model.DAO;

import Utils.DBUtils;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;

/** Ghi nhật ký kiểm toán (T5.6). Chỉ thêm dòng: không có sửa/xóa. Dùng qua {@link Model.Service.AuditLog}, không gọi thẳng. */
public class AuditLogDAO {

    public void insert(Integer actorUserId, String action, String targetType, String targetId, boolean success,
            String requestId, String metadataJson) {
        String sql = "INSERT INTO audit_log (actor_user_id, action, target_type, target_id, outcome, request_id, metadata) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try ( Connection conn = DBUtils.getConnection();  PreparedStatement ps = conn.prepareStatement(sql)) {
            if (actorUserId != null) {
                ps.setInt(1, actorUserId);
            } else {
                ps.setNull(1, Types.INTEGER);
            }
            ps.setString(2, action);
            ps.setString(3, targetType);
            ps.setString(4, targetId);
            ps.setString(5, success ? "SUCCESS" : "FAILED");
            ps.setString(6, requestId);
            ps.setString(7, metadataJson);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("AuditLogDAO.insert failed", e);
        }
    }
}
