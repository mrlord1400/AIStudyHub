package Utils;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.apache.tomcat.jdbc.pool.DataSource;
import org.apache.tomcat.jdbc.pool.PoolProperties;

/**
 * Hands out pooled JDBC connections to the ai_study_hub database (T6.1).
 *
 * Connection settings (DB_URL, DB_USER, DB_PASSWORD) come from {@link AppConfig}. The pool is the
 * {@code org.apache.tomcat.jdbc.pool} one, built lazily from those settings; credentials stay in
 * {@code app.properties}, never in a {@code context.xml} that lives in the repo.
 *
 * Pool settings (all optional):
 * <pre>
 * DB_POOL_MAX            20      most connections open at once (1..500)
 * DB_POOL_MIN_IDLE        2      connections kept ready (0..DB_POOL_MAX)
 * DB_POOL_MAX_WAIT_MS  10000     how long a caller waits for a free connection before getting an SQLException
 * </pre>
 *
 * If DB_URL, DB_USER or DB_PASSWORD change (for example {@link AppConfig#reload()} after editing the
 * file), the next call builds a new pool and retires the old one; connections still in use are closed
 * when their caller returns them.
 */
public class DBUtils {

    private static final Logger LOG = Logger.getLogger(DBUtils.class.getName());

    private static final String DRIVER = "com.microsoft.sqlserver.jdbc.SQLServerDriver";

    private static final Object LOCK = new Object();
    private static volatile Pool current;

    /** One pool plus the settings it was built from. */
    private static final class Pool {

        final String url;
        final String user;
        final String password;
        final DataSource dataSource;

        Pool(String url, String user, String password, DataSource dataSource) {
            this.url = url;
            this.user = user;
            this.password = password;
            this.dataSource = dataSource;
        }

        boolean sameSettings(String u, String us, String pw) {
            return Objects.equals(url, u) && Objects.equals(user, us) && Objects.equals(password, pw);
        }
    }

    /**
     * Returns a connection from the pool. The caller must close it (that returns it to the pool);
     * use try-with-resources. Throws {@link SQLException} when the database is unreachable or no
     * connection became free within DB_POOL_MAX_WAIT_MS.
     */
    public static Connection getConnection() throws SQLException {
        String url = AppConfig.require("DB_URL");
        String user = AppConfig.require("DB_USER");
        String password = AppConfig.require("DB_PASSWORD");

        Pool pool = current;
        if (pool == null || !pool.sameSettings(url, user, password)) {
            pool = replacePool(url, user, password);
        }
        return pool.dataSource.getConnection();
    }

    private static Pool replacePool(String url, String user, String password) {
        synchronized (LOCK) {
            Pool existing = current;
            if (existing != null && existing.sameSettings(url, user, password)) {
                return existing;
            }
            Pool fresh = new Pool(url, user, password, buildDataSource(url, user, password));
            current = fresh;
            if (existing != null) {
                LOG.info("Database settings changed: replacing the connection pool");
                // false = connections that are in use are closed when returned, not torn away from their caller
                existing.dataSource.close(false);
            }
            return fresh;
        }
    }

    private static DataSource buildDataSource(String url, String user, String password) {
        int max = clamp(AppConfig.getInt("DB_POOL_MAX", 20), 1, 500);
        int minIdle = clamp(AppConfig.getInt("DB_POOL_MIN_IDLE", 2), 0, max);
        int maxWaitMs = clamp(AppConfig.getInt("DB_POOL_MAX_WAIT_MS", 10_000), 100, 600_000);

        PoolProperties p = new PoolProperties();
        p.setDriverClassName(driverFor(url));
        p.setUrl(url);
        p.setUsername(user);
        p.setPassword(password);
        p.setMaxActive(max);
        p.setMaxIdle(max);
        p.setMinIdle(minIdle);
        p.setInitialSize(0);
        p.setMaxWait(maxWaitMs);
        // A pooled connection can go stale (SQL Server restart, idle timeout): check it when borrowed
        // so a restart costs one retry inside the pool instead of an error page.
        p.setTestOnBorrow(true);
        p.setValidationQuery("SELECT 1");
        p.setValidationInterval(15_000);
        p.setTestWhileIdle(true);
        p.setTimeBetweenEvictionRunsMillis(30_000);
        p.setMinEvictableIdleTimeMillis(60_000);
        // A caller that forgets to close a connection gets it back (and a log line naming the stack) instead of draining the pool.
        p.setRemoveAbandoned(true);
        p.setRemoveAbandonedTimeout(300);
        p.setLogAbandoned(true);
        p.setJmxEnabled(false);
        LOG.log(Level.INFO, "Database connection pool: max={0} minIdle={1} maxWaitMs={2}", new Object[]{max, minIdle, maxWaitMs});
        return new DataSource(p);
    }

    /** The SQL Server driver for the real app; other URLs (the offline harness uses H2) find their own driver. */
    private static String driverFor(String url) {
        return url != null && url.startsWith("jdbc:sqlserver:") ? DRIVER : null;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Pool numbers for monitoring and for checks: {active, idle}. {0, 0} when no pool exists. */
    public static int[] poolStats() {
        Pool pool = current;
        if (pool == null) {
            return new int[]{0, 0};
        }
        return new int[]{pool.dataSource.getNumActive(), pool.dataSource.getNumIdle()};
    }

    /** Closes the pool (context shutdown). A later {@link #getConnection()} builds a new one. */
    public static void shutdown() {
        synchronized (LOCK) {
            Pool existing = current;
            current = null;
            if (existing != null) {
                existing.dataSource.close(false);
                LOG.info("Database connection pool closed");
            }
        }
    }

    /**
     * Safely closes the database connection (returns it to the pool).
     * @param conn The Connection object to be closed.
     */
    public static void closeConnection(Connection conn) {
        if (conn != null) {
            try {
                if (!conn.isClosed()) {
                    conn.close();
                }
            } catch (SQLException e) {
                LOG.log(Level.WARNING, "Error closing the database connection", e);
            }
        }
    }
}
