package Model.Service;

import Model.DAO.SubscriptionDAO;
import Model.DAO.TransactionDAO;
import Model.DAO.UserDAO;
import Model.DTO.Transaction;
import Utils.AuditActions;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Mua và gia hạn Premium (T4.3, F-22). Mỗi thao tác là MỘT transaction: chiếm gói (có điều kiện) -> trừ tiền
 * (có điều kiện) -> ghi giao dịch WITHDRAW. Lỗi ở bất kỳ bước nào thì rollback tất cả.
 */
public class PremiumService {

    public static final int DEFAULT_PERIOD_DAYS = 30;

    /** Độ dài một kỳ Premium (ngày), từ cấu hình PREMIUM_PERIOD_DAYS (mặc định 30, kẹp trong 1..365). */
    public static int periodDays() {
        return Utils.AppConfig.getIntInRange("PREMIUM_PERIOD_DAYS", DEFAULT_PERIOD_DAYS, 1, 365);
    }

    public enum Result {
        /** Đã mua / gia hạn. */
        OK,
        /** Không đủ coin; không thay đổi gì. */
        INSUFFICIENT_BALANCE,
        /** Đã là Premium còn hạn (D-23); không trừ tiền. */
        ALREADY_PREMIUM,
        /** Không có user này. */
        USER_NOT_FOUND,
        /** Bộ lập lịch: user đã được gia hạn/hạ cấp bởi lượt khác, không còn đến hạn. */
        NOT_DUE
    }

    private final UserDAO userDAO = new UserDAO();
    private final TransactionDAO transactionDAO = new TransactionDAO();
    private final SubscriptionDAO subscriptionDAO = new SubscriptionDAO();

    /** User tự mua Premium. Thiếu giá cấu hình -> DataAccessException (không có giá dự phòng). */
    public Result purchase(int userId) {
        Result result = Tx.run(conn -> {
            int price = subscriptionDAO.getPremiumPriceCoins(conn);
            if (!userDAO.activatePremium(conn, userId, periodDays())) {
                return userDAO.exists(conn, userId) ? Result.ALREADY_PREMIUM : Result.USER_NOT_FOUND;
            }
            return charge(conn, userId, price);
        }, r -> r == Result.OK);
        audit(userId, AuditActions.PREMIUM_PURCHASE, userId, result, null);
        return result;
    }

    /** Bộ lập lịch gia hạn một user đã hết hạn; dùng chung đường trừ tiền với purchase. */
    public Result renew(int userId) {
        Result result = Tx.run(conn -> {
            int price = subscriptionDAO.getPremiumPriceCoins(conn);
            if (!userDAO.renewIfDue(conn, userId, periodDays())) {
                return Result.NOT_DUE;
            }
            return charge(conn, userId, price);
        }, r -> r == Result.OK);
        if (result != Result.NOT_DUE) {   // NOT_DUE: một lượt quét khác đã xử lý, không có gì xảy ra để ghi
            audit(null, AuditActions.PREMIUM_RENEW, userId, result, "scheduler");
        }
        return result;
    }

    /** Một dòng nhật ký cho mỗi lần thử thật sự (T5.6): thành công, hoặc bị từ chối kèm lý do. Không bao giờ làm hỏng thao tác. */
    private static void audit(Integer actor, String action, int userId, Result result, String source) {
        Map<String, Object> meta = new LinkedHashMap<String, Object>();
        if (result != Result.OK) {
            meta.put("result", result.name());
        }
        if (source != null) {
            meta.put("source", source);
        }
        AuditLog.record(actor, action, AuditActions.T_USER, userId, result == Result.OK, meta);
    }

    private Result charge(java.sql.Connection conn, int userId, int price) throws java.sql.SQLException {
        if (!userDAO.adjustBalance(conn, userId, -price)) {
            return Result.INSUFFICIENT_BALANCE;
        }
        Transaction t = new Transaction();
        t.setUserId(userId);
        t.setAmount(-price);
        t.setType("WITHDRAW");
        t.setStatus("SUCCESS");
        transactionDAO.insert(conn, t);
        return Result.OK;
    }
}
