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

    private final UserDAO userDAO = new UserDAO();
    private final SubscriptionDAO subscriptionDAO = new SubscriptionDAO();
    private final PremiumService premiumService = new PremiumService();

    /** Gửi cảnh báo cho user Premium sắp hết hạn trong 72h mà không đủ tiền gia hạn */
    public void processExpiryWarnings() {
        int premiumPrice = subscriptionDAO.getPremiumPriceCoins(); // không có giá dự phòng (F-23): thiếu giá -> dừng lượt quét này
        List<User> soonExpiring = userDAO.getPremiumUsersNeedingWarning(WARNING_HOURS_BEFORE_EXPIRY);

        for (User u : soonExpiring) {
            try {
                if (u.getBalance() < premiumPrice) {
                    boolean sent = EmailUtil.sendPremiumExpiryWarning(
                            u.getEmail(), u.getUsername(), WARNING_HOURS_BEFORE_EXPIRY);
                    if (sent) userDAO.markExpiryNotified(u.getUserId());
                } else {
                    // Đủ tiền -> không cần cảnh báo, đánh dấu để không quét lại liên tục
                    userDAO.markExpiryNotified(u.getUserId());
                }
            } catch (RuntimeException e) {
                // Một user lỗi không được chặn các user còn lại; lượt quét sau sẽ thử lại
                LOG.log(Level.SEVERE, "expiry warning failed userId=" + u.getUserId(), e);
            }
        }
    }

    /**
     * Tự động gia hạn hoặc hạ cấp các user Premium đã hết hạn. Số dư KHÔNG đọc trước ở đây (đã cũ khi dùng):
     * PremiumService.renew trừ tiền có điều kiện và báo INSUFFICIENT_BALANCE nếu không đủ.
     */
    public void processExpiredSubscriptions() {
        List<User> expiredUsers = userDAO.getExpiredPremiumUsers();

        for (User u : expiredUsers) {
            try {
                PremiumService.Result r = premiumService.renew(u.getUserId());
                if (r == PremiumService.Result.INSUFFICIENT_BALANCE) {
                    downgrade(u);
                }
                // NOT_DUE: một lượt quét khác hoặc chính user đã gia hạn/hạ cấp, không làm gì
            } catch (RuntimeException e) {
                // Một user lỗi không được chặn các user còn lại; lượt quét sau sẽ thử lại (renew đã rollback)
                LOG.log(Level.SEVERE, "renewal failed userId=" + u.getUserId(), e);
            }
        }
    }

    private void downgrade(User u) {
        if (userDAO.downgradeToFree(u.getUserId())) {
            EmailUtil.sendPremiumDowngraded(u.getEmail(), u.getUsername());
        }
    }
}
