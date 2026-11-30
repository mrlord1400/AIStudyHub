package Utils;

import Model.Service.SubscriptionRenewalService;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@WebListener
public class SubscriptionScheduler implements ServletContextListener {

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
                System.err.println("[SubscriptionScheduler] warnings: " + e.getMessage());
            }
            try {
                service.processExpiredSubscriptions();
            } catch (Exception e) {
                System.err.println("[SubscriptionScheduler] renewals: " + e.getMessage());
            }
        }, 1, 60, TimeUnit.SECONDS);
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        if (scheduler != null) scheduler.shutdownNow();
    }
}