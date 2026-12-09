package Utils;

import Model.Service.SubscriptionRenewalService;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebListener
public class SubscriptionScheduler implements ServletContextListener {

    private static final Logger LOG = Logger.getLogger(SubscriptionScheduler.class.getName());

    private ScheduledExecutorService scheduler;

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        scheduler = Executors.newSingleThreadScheduledExecutor();
        SubscriptionRenewalService service = new SubscriptionRenewalService();

        // Chạy mỗi giờ (điều chỉnh chu kỳ tùy nhu cầu thực tế)
        scheduler.scheduleAtFixedRate(() -> {
            // Hai lượt quét độc lập: lỗi ở lượt cảnh báo (vd. thiếu giá Premium) không được làm bỏ qua lượt gia hạn/hạ cấp
            try {
                service.processExpiryWarnings();
            } catch (Exception e) {
                LOG.log(Level.SEVERE, "expiry warnings pass failed", e);
            }
            try {
                service.processExpiredSubscriptions();
            } catch (Exception e) {
                LOG.log(Level.SEVERE, "expired subscriptions pass failed", e);
            }
        }, 1, 60, TimeUnit.SECONDS);
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        if (scheduler != null) scheduler.shutdownNow();
    }
}