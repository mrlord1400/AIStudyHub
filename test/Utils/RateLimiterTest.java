package Utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.function.LongSupplier;
import org.junit.Test;

public class RateLimiterTest {

    private long now = 1_000;

    private RateLimiter limiter(int max, int maxKeys) {
        return new RateLimiter(max, 60_000, maxKeys, new LongSupplier() {
            @Override
            public long getAsLong() {
                return now;
            }
        });
    }

    @Test
    public void blocksAfterTheLimitUntilTheWindowEnds() {
        RateLimiter r = limiter(2, 10);
        assertTrue(r.tryAcquire("a"));
        assertTrue(r.tryAcquire("a"));
        assertFalse(r.tryAcquire("a"));
        assertTrue("other keys are independent", r.tryAcquire("b"));

        now += 59_999;
        assertTrue(r.isBlocked("a"));
        assertEquals(1, r.retryAfterMs("a"));

        now += 1;
        assertFalse(r.isBlocked("a"));
        assertEquals(0, r.retryAfterMs("a"));
        assertTrue(r.tryAcquire("a"));
    }

    @Test
    public void releaseAndClearGiveAttemptsBack() {
        RateLimiter r = limiter(2, 10);
        r.hit("a");
        r.hit("a");
        r.release("a");
        assertFalse(r.isBlocked("a"));
        r.hit("a");
        assertTrue(r.isBlocked("a"));
        r.clear("a");
        assertFalse(r.isBlocked("a"));
    }

    @Test
    public void numberOfKeysIsBounded() {
        RateLimiter r = limiter(1, 3);
        for (int i = 0; i < 100; i++) {
            r.hit("key" + i);
        }
        assertEquals(3, r.size());
        assertTrue("the newest key is still counted", r.isBlocked("key99"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void refusesALimitOfZero() {
        limiter(0, 10);
    }
}
