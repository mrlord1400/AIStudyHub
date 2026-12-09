package Listener;

import Model.DAO.SubscriptionDAO;
import Model.DTO.Tier;
import Utils.AppConfig;
import Utils.FileStorage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.annotation.WebListener;

/**
 * Checks required configuration once at startup and logs the key NAMES that are present or missing
 * (never the values). A missing key does not stop deployment; instead every use of that setting fails
 * closed through {@link AppConfig#require(String)} ("Missing required config: KEY").
 */
@WebListener
public class ConfigValidationListener implements ServletContextListener {

    private static final Logger LOG = Logger.getLogger(ConfigValidationListener.class.getName());

    private static final String[] ALWAYS_REQUIRED = {
        "DB_URL", "DB_USER", "DB_PASSWORD",
        "SMTP_USER", "SMTP_PASSWORD",
        "STORAGE_DIR"
    };

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        List<String> required = new ArrayList<>(Arrays.asList(ALWAYS_REQUIRED));
        boolean aiEnabled = true;
        try {
            aiEnabled = AppConfig.getBoolean("AI_ENABLED", true);
        } catch (IllegalStateException e) {
            LOG.log(Level.SEVERE, "{0}; treating AI as enabled", e.getMessage());
        }
        if (aiEnabled) {
            required.add("GEMINI_API_KEY");
        }
        String[] keys = required.toArray(new String[0]);

        LOG.log(Level.INFO, "Config file: {0}", AppConfig.configFilePath());
        LOG.log(Level.INFO, "Config keys present: {0}", AppConfig.present(keys));

        for (String key : AppConfig.missing(keys)) {
            LOG.log(Level.SEVERE, "Missing required config: {0}", key);
        }

        // STORAGE_DIR: absolute, writable and outside the web application folder (T2.1)
        if (AppConfig.has(FileStorage.CONFIG_KEY)) {
            for (String problem : FileStorage.validateRoot(sce.getServletContext().getRealPath("/"))) {
                LOG.log(Level.SEVERE, "Storage misconfigured: {0}", problem);
            }
        }

        checkTiers();
    }

    /**
     * FREE và PREMIUM (Model.DTO.Tier) phải có dòng trong bảng subscriptions, nếu không đăng ký, mua Premium và giới hạn
     * dung lượng hỏng (T6.4). Chỉ ghi log: DB chưa sẵn sàng lúc khởi động không được làm hỏng việc triển khai.
     */
    private void checkTiers() {
        try {
            SubscriptionDAO dao = new SubscriptionDAO();
            for (int tierId : new int[]{Tier.FREE, Tier.PREMIUM}) {
                if (dao.getByTier(tierId) == null) {
                    LOG.log(Level.SEVERE, "subscriptions has no row for tier_id={0}: run ASH_Database.sql or insert it", tierId);
                }
            }
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Could not check the subscription tiers at startup (database not reachable yet?)", e);
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
    }
}
