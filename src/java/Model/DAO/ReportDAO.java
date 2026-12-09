package Model.DAO;

import Model.DTO.Report;
import Utils.DBUtils;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;

public class ReportDAO {

    /**
     * Thêm báo cáo PENDING chỉ khi người này chưa có báo cáo PENDING nào cho tài liệu (một câu lệnh có điều kiện, T4.7).
     * Người gọi phải đã khóa dòng tài liệu (cập nhật điểm trước) để hai request song song không cùng vượt qua điều kiện.
     *
     * @return true nếu đã thêm (và report.reportId được đồng bộ); false nếu đã có báo cáo PENDING
     */
    public boolean insertIfNoPending(Connection conn, Report report) throws SQLException {
        String sql = "INSERT INTO document_reports(document_id, reporter_id, reason_code, additional_details, status) "
                + "SELECT ?, ?, ?, ?, 'PENDING' WHERE NOT EXISTS (SELECT 1 FROM document_reports "
                + "WHERE reporter_id = ? AND document_id = ? AND status = 'PENDING')";
        try (PreparedStatement ps = conn.prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, report.getDocumentId());
            ps.setInt(2, report.getReporterId());
            ps.setString(3, report.getReasonCode());
            ps.setString(4, report.getDetails());
            ps.setInt(5, report.getReporterId());
            ps.setInt(6, report.getDocumentId());
            if (ps.executeUpdate() != 1) {
                return false;
            }
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    report.setReportId(rs.getInt(1));
                }
            }
            report.setStatus("PENDING");
            return true;
        }
    }

    /** Báo cáo PENDING của reporter trên tài liệu, đọc trong transaction của service (T4.7); null nếu không có. */
    public Report getPendingReport(Connection conn, int reportId, int reporterId, int documentId) throws SQLException {
        String sql = "SELECT report_id, document_id, reporter_id, reason_code, additional_details, status "
                + "FROM document_reports WHERE report_id = ? AND reporter_id = ? AND document_id = ? AND status = 'PENDING'";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, reportId);
            ps.setInt(2, reporterId);
            ps.setInt(3, documentId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                Report r = new Report();
                r.setReportId(rs.getInt("report_id"));
                r.setDocumentId(rs.getInt("document_id"));
                r.setReporterId(rs.getInt("reporter_id"));
                r.setReasonCode(rs.getString("reason_code"));
                r.setDetails(rs.getString("additional_details"));
                r.setStatus(rs.getString("status"));
                return r;
            }
        }
    }

    /**
     * Đổi lý do/chi tiết của báo cáo PENDING của chính reporter, so sánh với lý do cũ đã đọc (compare-and-set) để hai lần
     * sửa chồng nhau không cùng tính điểm theo một lý do cũ.
     *
     * @return true nếu đúng 1 dòng được sửa
     */
    public boolean changeReason(Connection conn, int reportId, int reporterId, String oldReason, String newReason, String details) throws SQLException {
        String sql = "UPDATE document_reports SET reason_code = ?, additional_details = ? "
                + "WHERE report_id = ? AND reporter_id = ? AND status = 'PENDING' AND reason_code = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, newReason);
            ps.setString(2, details);
            ps.setInt(3, reportId);
            ps.setInt(4, reporterId);
            ps.setString(5, oldReason);
            return ps.executeUpdate() == 1;
        }
    }

    /** Mã lý do của một báo cáo thuộc tài liệu, hoặc null nếu không có (đọc trong transaction của service). */
    public String getReasonCode(Connection conn, int reportId, int documentId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT reason_code FROM document_reports WHERE report_id = ? AND document_id = ?")) {
            ps.setInt(1, reportId);
            ps.setInt(2, documentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /** Xóa báo cáo; true chỉ cho đúng lần gọi đã xóa được dòng (hai admin xóa cùng lúc thì chỉ một người được trừ điểm). */
    public boolean deleteReport(Connection conn, int reportId, int documentId, String reasonCode) throws SQLException {
        String sql = "DELETE FROM document_reports WHERE report_id = ? AND document_id = ? AND reason_code = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, reportId);
            ps.setInt(2, documentId);
            ps.setString(3, reasonCode);
            return ps.executeUpdate() == 1;
        }
    }

    public boolean updateReport(Report report) {
        String sql = "UPDATE document_reports SET "
                   + "document_id = ?, reporter_id = ?, reason_code = ?, additional_details = ?, "
                   + "status = ?, resolved_at = ?, resolved_by_admin_id = ? "
                   + "WHERE report_id = ?";

        // 🔥 Khắc phục: Đưa connection vào try-with-resources để tự động đóng an toàn
        try (Connection conn = DBUtils.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            
            ps.setInt(1, report.getDocumentId());
            ps.setInt(2, report.getReporterId());
            ps.setString(3, report.getReasonCode());
            ps.setString(4, report.getDetails());
            ps.setString(5, report.getStatus());
            
            // Xử lý an toàn trường ngày tháng LocalDateTime có thể bị null
            if (report.getResolvedAt() != null) {
                ps.setTimestamp(6, Timestamp.valueOf(report.getResolvedAt()));
            } else {
                ps.setNull(6, java.sql.Types.TIMESTAMP);
            }
            
            // Xử lý an toàn trường Admin ID có thể bị null khi report ở trạng thái PENDING
            if (report.getAdminId() > 0) {
                ps.setInt(7, report.getAdminId());
            } else {
                ps.setNull(7, java.sql.Types.INTEGER);
            }
            
            ps.setInt(8, report.getReportId());

            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new DataAccessException("ReportDAO.updateReport failed", e);
        }
    }

    public boolean checkValid(int reporterId, int documentId) {
        String sql = "SELECT COUNT(*) FROM document_reports "
                   + "WHERE reporter_id = ? AND document_id = ? AND status = 'PENDING'";

        try (Connection conn = DBUtils.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            
            ps.setInt(1, reporterId);
            ps.setInt(2, documentId);
            
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1) == 0;
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("ReportDAO.checkValid failed", e);
        }
        return false; 
    }

    private static final String REPORT_COLUMNS = "report_id, document_id, reporter_id, reason_code, additional_details, "
            + "status, created_at, resolved_at, resolved_by_admin_id ";

    public List<Report> getReportList(int documentId) {
        return queryReports("SELECT " + REPORT_COLUMNS + "FROM document_reports WHERE document_id = ?",
                "ReportDAO.getReportList failed", documentId, -1, -1);
    }

    /** Một trang báo cáo của tài liệu, mới nhất trước, id làm khóa phụ (T6.3). */
    public List<Report> getReportListPage(int documentId, int offset, int size) {
        return queryReports("SELECT " + REPORT_COLUMNS + "FROM document_reports WHERE document_id = ? "
                + "ORDER BY created_at DESC, report_id DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                "ReportDAO.getReportListPage failed", documentId, offset, size);
    }

    public long countReports(int documentId) {
        try (Connection conn = DBUtils.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM document_reports WHERE document_id = ?")) {
            ps.setInt(1, documentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        } catch (SQLException e) {
            throw new DataAccessException("ReportDAO.countReports failed", e);
        }
    }

    /** offset &lt; 0 means "no paging": the SQL has only the document id placeholder. */
    private List<Report> queryReports(String sql, String errorText, int documentId, int offset, int size) {
        List<Report> list = new ArrayList<>();
        try (Connection conn = DBUtils.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setInt(1, documentId);
            if (offset >= 0) {
                ps.setInt(2, offset);
                ps.setInt(3, size);
            }

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Report report = new Report();
                    report.setReportId(rs.getInt("report_id"));
                    report.setDocumentId(rs.getInt("document_id"));
                    report.setReporterId(rs.getInt("reporter_id"));
                    report.setReasonCode(rs.getString("reason_code"));
                    report.setDetails(rs.getString("additional_details"));
                    report.setStatus(rs.getString("status"));

                    Timestamp createdTS = rs.getTimestamp("created_at");
                    if (createdTS != null) {
                        report.setCreatedAt(createdTS.toLocalDateTime());
                    }

                    Timestamp resolvedTS = rs.getTimestamp("resolved_at");
                    if (resolvedTS != null) {
                        report.setResolvedAt(resolvedTS.toLocalDateTime());
                    }

                    report.setAdminId(rs.getInt("resolved_by_admin_id"));

                    list.add(report);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException(errorText, e);
        }
        return list;
    }

    public Report getReportByUserAndDoc(int reporterId, int documentId) {
        String sql = "SELECT report_id, document_id, reporter_id, reason_code, additional_details, "
                   + "status, created_at, resolved_at, resolved_by_admin_id " // 🔥 Đồng bộ tên cột ở đây
                   + "FROM document_reports "
                   + "WHERE reporter_id = ? AND document_id = ? AND status = 'PENDING'";

        try (Connection conn = DBUtils.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            
            ps.setInt(1, reporterId);
            ps.setInt(2, documentId);
            
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Report report = new Report();
                    report.setReportId(rs.getInt("report_id"));
                    report.setDocumentId(rs.getInt("document_id"));
                    report.setReporterId(rs.getInt("reporter_id"));
                    report.setReasonCode(rs.getString("reason_code"));
                    report.setDetails(rs.getString("additional_details"));
                    report.setStatus(rs.getString("status"));
                    
                    java.sql.Timestamp createdTS = rs.getTimestamp("created_at");
                    if (createdTS != null) {
                        report.setCreatedAt(createdTS.toLocalDateTime());
                    }
                    
                    java.sql.Timestamp resolvedTS = rs.getTimestamp("resolved_at");
                    if (resolvedTS != null) {
                        report.setResolvedAt(resolvedTS.toLocalDateTime());
                    }
                    
                    report.setAdminId(rs.getInt("resolved_by_admin_id")); // 🔥 Đồng bộ mapping
                    
                    return report;
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("ReportDAO.getReportByUserAndDoc failed", e);
        }
        return null;
    }
}