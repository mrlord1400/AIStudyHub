package Utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** Money amounts: TransactionController parses a deposit with parseLongInRange(amount, 1, MAX_DEPOSIT). */
public class ValidationTest {

    private static Long coins(String text) {
        return Validation.parseLongInRange(text, 1, 10_000_000);
    }

    @Test
    public void wholeCoinsInsideTheRange() {
        assertEquals(Long.valueOf(1), coins("1"));
        assertEquals(Long.valueOf(50000), coins(" 50000 "));
        assertEquals(Long.valueOf(10_000_000), coins("10000000"));
    }

    @Test
    public void everythingElseIsRefused() {
        for (String text : new String[]{"0", "-5", "10000001", "1.5", "1,5", "1e12", "99999999999999999999",
            "NaN", "abc", "", null}) {
            assertNull(String.valueOf(text), coins(text));
        }
    }
}
