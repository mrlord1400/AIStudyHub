package Model.Service;

import Model.DAO.DocumentDAO;
import Model.DAO.ReportDAO;
import Model.DAO.ReportReasonDAO;
import Model.DTO.Report;
import Model.DTO.ReportReason;

/**
 * Tạo / sửa / xóa báo cáo cùng với điểm vi phạm của tài liệu trong MỘT transaction (T4.7, F-75). Điểm và cờ được
 * điều chỉnh bằng một câu UPDATE trong SQL, không đọc-sửa-ghi trong Java. Thứ tự khóa luôn là: dòng tài liệu trước,
 * dòng báo cáo sau; cập nhật điểm trước cũng làm các request báo cáo cùng một tài liệu xếp hàng lần lượt.
 */
public class ReportService {

    public enum Result {
        OK,
        /** Mã lý do không có trong cấu hình. */
        INVALID_REASON,
        /** Không có tài liệu / báo cáo (hoặc báo cáo không phải của người này, hoặc đã bị xử lý). */
        NOT_FOUND,
        /** Người này đã có một báo cáo PENDING cho tài liệu. */
        DUPLICATE_PENDING
    }

    private final ReportDAO reportDAO = new ReportDAO();
    private final DocumentDAO documentDAO = new DocumentDAO();
    private final ReportReasonDAO reasonDAO = new ReportReasonDAO();

    /** Thêm báo cáo PENDING và cộng điểm của lý do đó vào tài liệu. {@code report.reportId} được điền khi thành công. */
    public Result createReport(Report report) {
        ReportReason reason = reasonDAO.getReasonByCode(report.getReasonCode());
        if (reason == null) {
            return Result.INVALID_REASON;
        }
        return Tx.run(conn -> {
            // Cập nhật điểm trước: khóa dòng tài liệu, nên điều kiện "chưa có báo cáo PENDING" bên dưới được đánh giá tuần tự
            if (!documentDAO.applyReportScoreDelta(conn, report.getDocumentId(), reason.getBaseScore(), reason.getAutoFlagThreshold(), true)) {
                return Result.NOT_FOUND;
            }
            return reportDAO.insertIfNoPending(conn, report) ? Result.OK : Result.DUPLICATE_PENDING;
        }, r -> r == Result.OK);
    }

    /** Reporter đổi lý do của báo cáo PENDING của mình: điểm tài liệu đổi theo hiệu hai lý do. */
    public Result changeReason(int reportId, int reporterId, int documentId, String newReasonCode, String details) {
        ReportReason newReason = reasonDAO.getReasonByCode(newReasonCode);
        if (newReason == null) {
            return Result.INVALID_REASON;
        }
        return Tx.run(conn -> {
            Report old = reportDAO.getPendingReport(conn, reportId, reporterId, documentId);
            if (old == null) {
                return Result.NOT_FOUND;
            }
            ReportReason oldReason = reasonDAO.getReasonByCode(old.getReasonCode());
            double oldWeight = oldReason != null ? oldReason.getBaseScore() : 0.0;
            if (!documentDAO.applyReportScoreDelta(conn, documentId, newReason.getBaseScore() - oldWeight, newReason.getAutoFlagThreshold(), false)) {
                return Result.NOT_FOUND;
            }
            // So khớp lý do cũ đã đọc: nếu có lần sửa khác chen vào thì 0 dòng -> rollback cả phần điểm
            return reportDAO.changeReason(conn, reportId, reporterId, old.getReasonCode(), newReasonCode, details) ? Result.OK : Result.NOT_FOUND;
        }, r -> r == Result.OK);
    }

    /** Admin xóa một báo cáo và hoàn lại điểm của nó (kể cả khi báo cáo đã REVIEWED/DISMISSED, như trước đây). */
    public Result adminDeleteReport(int reportId, int documentId) {
        return Tx.run(conn -> {
            String reasonCode = reportDAO.getReasonCode(conn, reportId, documentId);
            if (reasonCode == null) {
                return Result.NOT_FOUND;
            }
            ReportReason reason = reasonDAO.getReasonByCode(reasonCode);
            double weight = reason != null ? reason.getBaseScore() : 0.0;
            double threshold = reason != null ? reason.getAutoFlagThreshold() : 999.0;
            documentDAO.applyReportScoreDelta(conn, documentId, -weight, threshold, false);
            return reportDAO.deleteReport(conn, reportId, documentId, reasonCode) ? Result.OK : Result.NOT_FOUND;
        }, r -> r == Result.OK);
    }
}
