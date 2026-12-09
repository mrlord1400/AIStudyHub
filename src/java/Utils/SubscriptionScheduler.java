package Utils;

import Model.Service.SubscriptionRenewalService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;

/**
 * Hourly Premium expiry job (T6.6): warnings, then renewals / downgrades.
 *
 * <ul>
 * <li>Period: {@code SCHEDULER_PERIOD_SECONDS}, default 3600, kept in 10..86400. The next pass starts one period after
 * the previous one FINISHED (fixed delay), so a slow pass never overlaps itself.</li>
 * <li>Every pass logs its start, its result counts and its duration; a failed pass logs the exception with its stack.
 * The warnings pass and the renewals pass are independent: a failure in one does not skip the other.</li>
 * <li><b>One instance only.</b> Nothing coordinates two application instances against one database. What keeps a
 * second instance (or an overlapping run) from charging twice is that every renewal and downgrade is a conditional
 * UPDATE ({@code WHERE tier_id = PREMIUM AND expires_at <= now}) inside one transaction (T4.3): the second attempt
 * finds nothing due. Warning e-mails could be sent twice by two instances, so still run one.</li>
 * </ul>
 */
@WebListener
public class SubscriptionScheduler implements ServletContextListener {

    private static final Logger LOG = Logger.getLogger(SubscriptionScheduler.class.getName());

    public static final int DEFAULT_PERIOD_SECONDS = 3600;

    private ScheduledExecutorService scheduler;

    /** Seconds between the end of one pass and the start of the next. */
    public static int periodSeconds() {
        return AppConfig.getIntInRange("SCHEDULER_PERIOD_SECONDS", DEFAULT_PERIOD_SECONDS, 10, 86_400);
    }

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        int period = periodSeconds();
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "aistudyhub-subscription-scheduler");
            t.setDaemon(true);
            return t;
        });
        SubscriptionRenewalService service = new SubscriptionRenewalService();
        scheduler.scheduleWithFixedDelay(() -> runOnce(service), Math.min(60, period), period, TimeUnit.SECONDS);
        LOG.log(Level.INFO, "subscription scheduler started: first pass in {0} s, then {1} s after each pass ends (single instance only)",
                new Object[]{String.valueOf(Math.min(60, period)), String.valueOf(period)});
    }

    /** One scheduled pass. Never throws (an exception would cancel all later runs of a scheduled task). */
    public static void runOnce(SubscriptionRenewalService service) {
        long started = System.nanoTime();
        LOG.info("subscription pass started");
        String warnings;
        String renewals;
        try {
            warnings = "warnings[" + service.processExpiryWarnings() + "]";
        } catch (RuntimeException e) {
            // Hai lượt quét độc lập: lỗi ở lượt cảnh báo (vd. thiếu giá Premium) không được làm bỏ qua lượt gia hạn/hạ cấp
            warnings = "warnings[FAILED]";
            LOG.log(Level.SEVERE, "expiry warnings pass failed", e);
        }
        try {
            renewals = "renewals[" + service.processExpiredSubscriptions() + "]";
        } catch (RuntimeException e) {
            renewals = "renewals[FAILED]";
            LOG.log(Level.SEVERE, "expired subscriptions pass failed", e);
        }
        LOG.log(Level.INFO, "subscription pass finished in {0} ms: {1} {2}",
                new Object[]{String.valueOf((System.nanoTime() - started) / 1_000_000L), warnings, renewals});
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        if (scheduler == null) {
            return;
        }
        // Let a pass that is running finish its current user (it is mid-transaction), then stop.
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(10, TimeUnit.SECONDS)) {
                LOG.warning("subscription pass still running after 10 s; interrupting it");
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
        LOG.info("subscription scheduler stopped");
    }
}
