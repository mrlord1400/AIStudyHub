import Utils.DBUtils;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/** Phase 6: T6.1 pool, T6.2 Gemini, T6.3 pagination, T6.4 quotas/tiers, T6.5 LIKE escaping, T6.6 scheduler. */
public class T6Test {

    public static void main(String[] args) throws Exception {
        // Pool settings are read when the pool is first built, so set them before anything touches DBUtils.
        System.setProperty("DB_POOL_MAX", "5");
        System.setProperty("DB_POOL_MAX_WAIT_MS", "500");
        Db.init();

        t61Pool();

        Db.done();
    }

    // ---------------------------------------------------------------- T6.1
    static void t61Pool() throws Exception {
        // 200 borrowers on 16 threads against a pool of 5: nobody fails, never more than 5 open
        AtomicInteger peak = new AtomicInteger();
        AtomicInteger errors = new AtomicInteger();
        ExecutorService ex = Executors.newFixedThreadPool(16);
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            fs.add(ex.submit((Callable<Void>) () -> {
                try (Connection c = DBUtils.getConnection()) {
                    peak.accumulateAndGet(DBUtils.poolStats()[0], Math::max);
                    Thread.sleep(2);
                    c.createStatement().execute("SELECT 1");
                } catch (Exception e) {
                    errors.incrementAndGet();
                    e.printStackTrace();
                }
                return null;
            }));
        }
        for (Future<?> f : fs) {
            f.get();
        }
        ex.shutdown();
        Db.check("T6.1 200 requests through a pool of 5: no connection errors", errors.get() == 0);
        Db.check("T6.1 never more than DB_POOL_MAX connections active (peak " + peak.get() + ")", peak.get() >= 1 && peak.get() <= 5);
        Db.check("T6.1 every connection is back in the pool afterwards", DBUtils.poolStats()[0] == 0);

        // Exhausted pool: the sixth caller waits DB_POOL_MAX_WAIT_MS and gets an SQLException, not a hang
        List<Connection> held = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            held.add(DBUtils.getConnection());
        }
        long t0 = System.nanoTime();
        boolean threw = false;
        try (Connection c = DBUtils.getConnection()) {
            // must not get here
        } catch (SQLException e) {
            threw = true;
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        Db.check("T6.1 an exhausted pool answers with SQLException after the wait (" + ms + " ms)", threw && ms < 5000);
        for (Connection c : held) {
            c.close();
        }
        try (Connection c = DBUtils.getConnection()) {
            Db.check("T6.1 the pool serves again once connections are returned", c.isValid(2));
        }

        // Changed settings give a new pool (the offline tests rely on this, and so does AppConfig.reload())
        String old = System.getProperty("DB_URL");
        System.setProperty("DB_URL", "jdbc:h2:mem:other;MODE=MSSQLServer;DB_CLOSE_DELAY=-1");
        try (Connection c = DBUtils.getConnection()) {
            Db.check("T6.1 changing DB_URL switches the pool to the new database", c.getMetaData().getURL().contains("other"));
        } finally {
            System.setProperty("DB_URL", old);
        }
        try (Connection c = DBUtils.getConnection()) {
            Db.check("T6.1 and back again", c.getMetaData().getURL().contains(":ash"));
        }

        // A bad URL fails fast and does not poison the next good call
        System.setProperty("DB_URL", "jdbc:h2:tcp://127.0.0.1:1/nope");
        boolean bad = false;
        try (Connection c = DBUtils.getConnection()) {
            // must not get here
        } catch (SQLException e) {
            bad = true;
        } finally {
            System.setProperty("DB_URL", old);
        }
        Db.check("T6.1 an unreachable database is an SQLException", bad);
        try (Connection c = DBUtils.getConnection()) {
            Db.check("T6.1 the good database still works after a bad one", c.isValid(2));
        }

        DBUtils.shutdown();
        Db.check("T6.1 shutdown closes the pool", DBUtils.poolStats()[0] == 0 && DBUtils.poolStats()[1] == 0);
        try (Connection c = DBUtils.getConnection()) {
            Db.check("T6.1 a new pool is built after shutdown", c.isValid(2));
        }
    }
}
