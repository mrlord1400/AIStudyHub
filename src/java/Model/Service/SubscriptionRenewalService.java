package Model.Service;

import Model.DAO.SubscriptionDAO;
import Model.DAO.UserDAO;
import Model.DTO.User;
import Utils.EmailUtil;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

public class SubscriptionRenewalService {

    private static final Logger LOG = Logger.getLogger(SubscriptionRenewalService.class.getName());

    private static final int WARNING_HOURS_BEFORE_EXPIRY = 72;

    /** What one pass did, for the scheduler's log line (counts only, no user data). */
    public static final class Summary {

        public int considered;
        public int warned;
        public int markedWithoutWarning;
        public int renewed;
        public int downgraded;
        public int notDue;
        public int failed;

        @Override
        public String toString() {
            return "considered=" + considered + " warned=" + warned + " markedWithoutWarning=" + markedWithoutWarning
                    + " renewed=" + renewed + " downgraded=" + downgraded + " notDue=" + notDue + " failed=" + failed;
        }
    }

    private final UserDAO userDAO = new UserDAO();
    private final SubscriptionDAO subscriptionDAO = new SubscriptionDAO();
    private final PremiumService premiumService = new PremiumService();

    /** Gửi cảnh báo cho user Premium sắp hết hạn trong 72h mà không đủ tiền gia hạn */
    public Summary processExpiryWarnings() {
        Summary summary = new Summary();
        int premiumPrice = subscriptionDAO.getPremiumPriceCoins(); // không có giá dự phòng (F-23): thiếu giá -> dừng lượt quét này
        List<User> soonExpiring = userDAO.getPremiumUsersNeedingWarning(WARNING_HOURS_BEFORE_EXPIRY);
        summary.considered = soonExpiring.size();

        for (User u : soonExpiring) {
            try {
                if (u.getBalance() < premiumPrice) {
                    boolean sent = EmailUtil.sendPremiumExpiryWarning(
                            u.getEmail(), u.getUsername(), WARNING_HOURS_BEFORE_EXPIRY);
                    if (sent) {
                        userDAO.markExpiryNotified(u.getUserId());
                        summary.warned++;
                    } else {
                        summary.failed++; // gửi mail không được; lượt quét sau sẽ thử lại
                    }
                } else {
                    // Đủ tiền -> không cần cảnh báo, đánh dấu để không quét lại liên tục
                    userDAO.markExpiryNotified(u.getUserId());
                    summary.markedWithoutWarning++;
                }
            } catch (RuntimeException e) {
                // Một user lỗi không được chặn các user còn lại; lượt quét sau sẽ thử lại
                summary.failed++;
                LOG.log(Level.SEVERE, "expiry warning failed userId=" + u.getUserId(), e);
            }
        }
        return summary;
    }

    /**
     * Tự động gia hạn hoặc hạ cấp các user Premium đã hết hạn. Số dư KHÔNG đọc trước ở đây (đã cũ khi dùng):
     * PremiumService.renew trừ tiền có điều kiện và báo INSUFFICIENT_BALANCE nếu không đủ.
     */
    public Summary processExpiredSubscriptions() {
        Summary summary = new Summary();
        List<User> expiredUsers = userDAO.getExpiredPremiumUsers();
        summary.considered = expiredUsers.size();

        for (User u : expiredUsers) {
            try {
                PremiumService.Result r = premiumService.renew(u.getUserId());
                if (r == PremiumService.Result.OK) {
                    summary.renewed++;
                } else if (r == PremiumService.Result.INSUFFICIENT_BALANCE) {
                    if (downgrade(u)) {
                        summary.downgraded++;
                    } else {
                        summary.notDue++; // đã bị lượt khác hạ cấp / gia hạn giữa chừng
                    }
                } else {
                    // NOT_DUE: một lượt quét khác hoặc chính user đã gia hạn/hạ cấp, không làm gì
                    summary.notDue++;
                }
            } catch (RuntimeException e) {
                // Một user lỗi không được chặn các user còn lại; lượt quét sau sẽ thử lại (renew đã rollback)
                summary.failed++;
                LOG.log(Level.SEVERE, "renewal failed userId=" + u.getUserId(), e);
            }
        }
        return summary;
    }

    private boolean downgrade(User u) {
        if (userDAO.downgradeToFree(u.getUserId())) {
            EmailUtil.sendPremiumDowngraded(u.getEmail(), u.getUsername());
            return true;
        }
        return false;
    }
}
